package com.jchuang1977.wallgo;

import android.content.SharedPreferences;
import android.os.Handler;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.UUID;

/** A two-player match. The same messages can travel over either available line. */
final class OnlineSession implements BrokerLink.Listener {
    interface Listener {
        void changed(boolean boardChanged);
        void notice(String message);
        void returnedToLobby(String message);
        void rematchRequested();
        void turnClockChanged();
    }
    private static final String BASE="wallgo/v1/rooms/";
    static final String SAVE="onlineGame";
    static final long SAVE_AGE=90000;
    static final long TURN_MS=30000;
    private final Handler handler;
    private final SharedPreferences prefs;
    private final Lobby lobby;
    private final Listener listener;
    private final String clientId;
    private final BrokerLink[] links=new BrokerLink[BrokerLink.URLS.length];
    private final boolean[] live=new boolean[BrokerLink.URLS.length];
    private final String room,name;
    private final boolean publicRoom;
    private final int role;
    private String matchId,peerId="",peerName="對手";
    private int round;
    private Game game=new Game();
    private JSONArray actions=new JSONArray();
    private boolean started,ready,foreground=true,closed,terminal,boardFinished,rematchPrompt,syncing,rematchWaiting,opponentTimedOut;
    private String endReason="";
    private long lastBeat,deadline,lastSync,lastPush,lastAnnounce,turnDeadline;
    private String peerState="";
    private int peerPly=-1;
    private String peerHash="";
    private JSONObject pending;
    private final Runnable tick=new Runnable(){public void run(){
        if(closed)return;
        long now=System.currentTimeMillis();
        if(started&&!terminal&&turnDeadline>0){
            if(foreground&&ready()&&connected()&&game.owner()==role&&now>=turnDeadline)automaticMove();
            listener.turnClockChanged();
        }
        if(started&&!terminal&&lastBeat>0&&foreground&&connected()){
            if(deadline==0&&now-lastBeat>=10000){deadline=now+30000;listener.changed(false);}
            if(deadline>0){
                if(now>=deadline){
                    terminal=true;opponentTimedOut=true;endReason="對手離線逾時判負";ready=false;deadline=0;turnDeadline=0;
                    game.phase=2;game.winner=role;clearSave();sendTimeout();listener.changed(true);listener.notice("對手離線逾時，您獲勝！");
                }
                else listener.changed(false);
            }
        }
        if(now-lastAnnounce>=4000){
            lastAnnounce=now;
            if(foreground&&(!terminal||boardFinished)){
                if(role==1&&!started)announce();
                if(started){
                    presence("online");
                    if(!ready&&role==2)join();
                    if(!ready&&role==1&&!terminal)startMessage();
                    if(rematchWaiting&&role==2)send("control",envelope("REMATCH_REQ",peerId));
                }
                else if(role==2)join();
            }
        }
        handler.postDelayed(this,1000);
    }};
    OnlineSession(Handler handler,SharedPreferences prefs,Lobby lobby,Listener listener,String room,String name,
                  boolean publicRoom,int role,JSONObject saved) {
        this.handler=handler;this.prefs=prefs;this.lobby=lobby;this.listener=listener;
        this.room=room;this.name=name;this.publicRoom=publicRoom;this.role=role;
        String id=prefs.getString("clientId","");
        if(id.isEmpty()){id=UUID.randomUUID().toString();prefs.edit().putString("clientId",id).apply();}
        clientId=id;matchId=role==1?UUID.randomUUID().toString():"";
        if(saved!=null)try{
            matchId=saved.getString("matchId");peerId=saved.optString("peerId");peerName=saved.optString("peerName","對手");
            round=saved.optInt("round");actions=new JSONArray(saved.getString("actions"));
            game=replay(actions);started=true;turnDeadline=saved.optLong("turnDeadline",0);
        }catch(Exception ignored){started=false;actions=new JSONArray();game=new Game();}
    }
    void start(){for(int i=0;i<links.length;i++)openLine(i);handler.post(tick);}
    private void openLine(int line){
        if(closed)return;
        String will=null,payload=null;
        try{will=base()+"presence/"+clientId;payload=new JSONObject().put("clientId",clientId).put("nickname",name).put("state","offline").put("matchId",matchId).toString();}catch(Exception ignored){}
        links[line]=new BrokerLink(handler,line,new String[]{base()+"control",base()+"moves",base()+"sync",base()+"presence/+"},will,payload,this);
        links[line].start();
    }
    private String base(){return BASE+room+"/";}
    String room(){return room;}
    String peerName(){return peerName;}
    int role(){return role;}
    int round(){return round;}
    boolean publicRoom(){return publicRoom;}
    boolean started(){return started;}
    boolean ready(){return ready&&!terminal&&!syncing;}
    boolean connected(){for(boolean b:live)if(b)return true;return false;}
    Game game(){return game;}
    long deadline(){return deadline;}
    String endReason(){return endReason;}
    long turnRemaining(){return turnDeadline==0?0:Math.max(0,turnDeadline-System.currentTimeMillis());}
    boolean showTurnClock(){return started&&!terminal&&turnDeadline>0;}
    private void startTurn(){turnDeadline=System.currentTimeMillis()+TURN_MS;}
    String lineName(){for(int i=0;i<live.length;i++)if(live[i])return BrokerLink.NAMES[i];return "連線中";}
    private int preferred(){for(int i=0;i<live.length;i++)if(live[i])return i;return -1;}
    void discovered(int line){if(!closed&&foreground&&publicRoom&&role==1&&!started&&line==preferred())lobby.announce(line,room,name,true);}
    private void announce(){int line=preferred();if(publicRoom&&role==1&&!started&&line>=0)lobby.announce(line,room,name,true);}
    private void unlist(){for(int i=0;i<live.length;i++)lobby.announce(i,room,name,false);}
    public void connected(int line){
        if(closed)return;live[line]=true;
        if(!started){if(role==1)announce();else join();}
        else {
            if(role==1&&!peerId.isEmpty())startMessage();
            if(role==2)join();
            presence(foreground?"online":"away");syncRequest();pushHistory();
        }
        listener.changed(false);
    }
    public void disconnected(int line){
        if(closed)return;
        live[line]=false;
        if(!connected()){ready=false;deadline=0;}
        else if(role==1&&!started)announce();
        listener.changed(false);
        handler.postDelayed(()->{if(!closed&&!live[line])openLine(line);},4000);
    }
    private JSONObject envelope(String type,String to){
        JSONObject m=new JSONObject();
        try{m.put("type",type).put("sender",clientId).put("to",to).put("matchId",matchId).put("round",round).put("name",name);}catch(Exception ignored){}
        return m;
    }
    private void send(String channel,JSONObject m){
        String payload=m.toString();
        for(int i=0;i<links.length;i++)if(live[i]&&links[i]!=null)links[i].send(base()+channel,payload,false);
    }
    private void join(){send("control",envelope("JOIN",peerId));}
    private void startMessage(){send("control",envelope("START",peerId));}
    private void sendTimeout(){
        if(opponentTimedOut&&!peerId.isEmpty())try{send("control",envelope("OPPONENT_TIMEOUT",peerId).put("winner",role));}catch(Exception ignored){}
    }
    private void presence(String state){
        if(!started)return;
        try{
            JSONObject m=envelope("PRESENCE",peerId).put("clientId",clientId).put("nickname",name)
                    .put("state",state).put("ply",game.step).put("stateHash",game.fingerprint()).put("ts",System.currentTimeMillis());
            if(turnDeadline>0&&game.owner()==role)m.put("turnRemainingMs",turnRemaining());
            for(int i=0;i<links.length;i++)if(live[i]&&links[i]!=null)links[i].send(base()+"presence/"+clientId,m.toString(),true);
        }catch(Exception ignored){}
    }
    void foreground(boolean value){
        foreground=value;
        if(closed)return;
        if(!value){if(!terminal){presence("away");save();}if(!started)unlist();}
        else if(connected()&&!terminal){if(started){presence("online");syncRequest();}else if(role==1)announce();else join();}
    }
    private void syncRequest(){
        if(!started||terminal||syncing||peerId.isEmpty())return;
        long now=System.currentTimeMillis();if(now-lastSync<2000)return;lastSync=now;
        syncing=true;listener.changed(false);
        send("sync",envelope("SYNC_REQ",peerId));
        int expected=round;handler.postDelayed(()->{
            if(!closed&&!terminal&&round==expected&&syncing)send("sync",envelope("SYNC_REQ",peerId));
        },2500);
        handler.postDelayed(()->{
            if(!closed&&round==expected&&syncing&&System.currentTimeMillis()-lastSync>=5500){
                syncing=false;lastSync=System.currentTimeMillis();listener.changed(false);
            }
        },5600);
    }
    private void pushHistory(){
        if(!started||terminal&&!boardFinished||peerId.isEmpty())return;
        long now=System.currentTimeMillis();if(now-lastPush<2000)return;lastPush=now;
        try{send("sync",envelope("SYNC_RES",peerId).put("actions",actions).put("stateHash",game.fingerprint()));}catch(Exception ignored){}
    }
    boolean act(JSONObject action){
        if(!ready()||!connected()||game.phase==2||game.owner()!=role)return false;
        if(turnDeadline>0&&System.currentTimeMillis()>=turnDeadline)return automaticMove();
        return submit(action);
    }
    private boolean automaticMove(){
        try{
            JSONObject a=new JSONObject();
            if(game.phase==0){
                for(int at=0;at<49;at++)if(game.cells[at]==0)
                    return submit(a.put("kind","place").put("at",at));
            }else if(game.phase==1){
                for(int from=0;from<49;from++)if(game.cells[from]==role)
                    for(int to:game.reachable(from))for(int n:Game.neighbors(to)){
                        int edge=Game.wall(to,n);
                        if(!game.walls[edge])return submit(a.put("kind","move").put("from",from).put("to",to).put("edge",edge));
                    }
            }
        }catch(Exception ignored){}
        return false;
    }
    private boolean submit(JSONObject action){
        int ply=game.step;
        if(!apply(game,action,role))return false;
        try{
            actions.put(new JSONObject(action.toString()));
            JSONObject m=envelope("MOVE",peerId).put("ply",ply).put("action",action).put("stateHash",game.fingerprint());
            pending=m;send("moves",m);
            handler.postDelayed(()->{
                if(!closed&&pending==m&&peerPly<=ply){send("moves",m);pending=null;}
            },2200);
        }catch(Exception ignored){}
        afterAction();listener.changed(true);return true;
    }
    private static boolean apply(Game g,JSONObject a,int player){
        if(g.phase==2||g.owner()!=player)return false;
        String kind=a.optString("kind");
        if(kind.equals("place"))return g.place(a.optInt("at",-1));
        return kind.equals("move")&&g.move(a.optInt("from",-1),a.optInt("to",-1),a.optInt("edge",-1));
    }
    private static Game replay(JSONArray list) throws Exception {
        if(list.length()>100)throw new IllegalArgumentException();
        Game result=new Game();
        for(int i=0;i<list.length();i++)if(!apply(result,list.getJSONObject(i),result.owner()))throw new IllegalArgumentException();
        return result;
    }
    private void afterAction(){
        if(game.phase==2){terminal=true;boardFinished=true;syncing=false;deadline=0;turnDeadline=0;clearSave();}
        else {startTurn();save();}
    }
    private void save(){
        if(!started||terminal)return;
        try{
            JSONObject data=new JSONObject().put("room",room).put("name",name).put("public",publicRoom).put("role",role)
                    .put("matchId",matchId).put("round",round).put("peerId",peerId).put("peerName",peerName)
                    .put("line",preferred()).put("actions",actions).put("turnDeadline",turnDeadline).put("updatedAt",System.currentTimeMillis());
            prefs.edit().putString(SAVE,data.toString()).apply();
        }catch(Exception ignored){}
    }
    private void clearSave(){
        try{
            String raw=prefs.getString(SAVE,"");
            if(raw.isEmpty()||new JSONObject(raw).optString("matchId").equals(matchId))prefs.edit().remove(SAVE).apply();
        }catch(Exception ignored){}
    }
    public void message(int line,String topic,String payload){
        if(closed)return;
        try {
            JSONObject m=new JSONObject(payload);
            String sender=m.optString("sender",m.optString("clientId")),type=m.optString("type");
            if(sender.equals(clientId)||sender.isEmpty())return;
            String to=m.optString("to");if(!to.isEmpty()&&!to.equals(clientId))return;
            if(type.equals("JOIN")&&role==1&&!terminal){
                if(started&&!peerId.equals(sender)){send("control",envelope("FULL",sender));return;}
                if(!started){peerId=sender;peerName=m.optString("name","玩家");started=true;lastBeat=System.currentTimeMillis();unlist();save();listener.changed(true);}
                startMessage();return;
            }
            if(type.equals("FULL")&&role==2&&!started){listener.returnedToLobby("房間已滿");return;}
            if(type.equals("START")&&role==2){
                String incoming=m.optString("matchId");int r=m.optInt("round");
                if(incoming.isEmpty()||(!peerId.isEmpty()&&!peerId.equals(sender)))return;
                if(started&&!matchId.equals(incoming)&&!(terminal&&r==round+1))return;
                if(started&&matchId.equals(incoming)&&ready){send("control",envelope("READY",sender));return;}
                if(!started||!matchId.equals(incoming)){game=new Game();actions=new JSONArray();round=r;terminal=false;boardFinished=false;matchId=incoming;}
                peerId=sender;peerName=m.optString("name","房主");started=true;ready=true;lastBeat=System.currentTimeMillis();deadline=0;
                if(turnDeadline==0)startTurn();
                send("control",envelope("READY",peerId));presence("online");save();syncRequest();listener.changed(true);return;
            }
            if(!started||!sender.equals(peerId))return;
            if(topic.equals(base()+"presence/"+peerId)){
                String state=m.optString("state");long now=System.currentTimeMillis();
                String incoming=m.optString("matchId");if(!incoming.isEmpty()&&!matchId.equals(incoming)&&!state.equals("offline"))return;
                if(terminal){
                    if(opponentTimedOut&&matchId.equals(incoming))sendTimeout();
                    if(boardFinished&&state.equals("online")&&matchId.equals(incoming)){
                        peerPly=m.optInt("ply",-1);if(peerPly<game.step)pushHistory();
                    }
                    return;
                }
                if(state.equals("online")){
                    if(now-m.optLong("ts",now)>10000)return;
                    boolean changed=deadline!=0||!peerState.equals("online");
                    lastBeat=now;deadline=0;peerState="online";peerPly=m.optInt("ply",-1);peerHash=m.optString("stateHash");
                    long remaining=m.optLong("turnRemainingMs",-1);
                    if(peerPly==game.step&&game.owner()!=role&&remaining>=0&&remaining<=TURN_MS){
                        long estimate=now+remaining;
                        turnDeadline=turnDeadline==0?estimate:Math.min(turnDeadline,estimate);
                    }
                    if(changed)listener.changed(false);
                    if(peerPly>game.step||peerPly==game.step&&!peerHash.equals(game.fingerprint())&&role==2)syncRequest();
                    else if(peerPly<game.step||peerPly==game.step&&!peerHash.equals(game.fingerprint())&&role==1)pushHistory();
                }else if(state.equals("away")||state.equals("offline")){
                    if(deadline==0){deadline=now+30000;peerState=state;listener.changed(false);}
                }
                return;
            }
            if(!matchId.equals(m.optString("matchId")))return;
            if(type.equals("OPPONENT_TIMEOUT")&&!terminal&&m.optInt("winner",0)==3-role){
                terminal=true;ready=false;syncing=false;deadline=0;turnDeadline=0;endReason="您離線逾時判負";
                game.phase=2;game.winner=3-role;clearSave();listener.changed(true);listener.notice("您離線逾時，本局判負");return;
            }
            if(type.equals("READY")&&role==1&&!terminal){boolean wasReady=ready;ready=true;lastBeat=System.currentTimeMillis();if(turnDeadline==0)startTurn();save();presence("online");pushHistory();if(!wasReady)listener.changed(false);return;}
            if(type.equals("RESIGN")&&!terminal){
                terminal=true;deadline=0;clearSave();listener.returnedToLobby("對手「"+peerName+"」已放棄對局，您獲勝！");return;
            }
            if(type.equals("REMATCH_REQ")&&role==1&&terminal&&game.phase==2){
                if(!rematchPrompt){rematchPrompt=true;listener.rematchRequested();}return;
            }
            if(type.equals("REMATCH_NO")&&role==2&&rematchWaiting){rematchWaiting=false;listener.notice("房主暫時不開始下一局");return;}
            if(type.equals("SYNC_REQ")){if(opponentTimedOut)sendTimeout();else pushHistory();return;}
            if(terminal)return;
            if(type.equals("MOVE")){
                int ply=m.optInt("ply",-1);
                if(ply<game.step)return;
                if(ply!=game.step){syncRequest();return;}
                JSONObject a=m.getJSONObject("action");Game candidate=replay(actions);
                if(!apply(candidate,a,3-role)||!candidate.fingerprint().equals(m.optString("stateHash"))){syncRequest();return;}
                game=candidate;actions.put(a);peerPly=game.step;pending=null;afterAction();listener.changed(true);return;
            }
            if(type.equals("SYNC_RES")){
                JSONArray incoming=m.getJSONArray("actions");Game candidate=replay(incoming);
                if(!candidate.fingerprint().equals(m.optString("stateHash")))return;
                if(syncing){syncing=false;listener.changed(false);}
                if(candidate.step>game.step||candidate.step==game.step&&role==2&&!candidate.fingerprint().equals(game.fingerprint())){
                    game=candidate;actions=incoming;pending=null;afterAction();listener.changed(true);
                }
            }
        }catch(Exception ignored){}
    }
    void resign(){if(started&&!terminal)send("control",envelope("RESIGN",peerId));clearSave();stop(false);}
    void requestRematch(){
        if(!terminal||!boardFinished||!connected())return;
        if(role==1&&peerPly<game.step){pushHistory();listener.notice("等待對手同步最後一手");return;}
        if(role==1)nextRound();else if(!rematchWaiting){rematchWaiting=true;send("control",envelope("REMATCH_REQ",peerId));}
    }
    boolean canRematch(){return boardFinished&&connected();}
    void answerRematch(boolean accept){
        rematchPrompt=false;
        if(accept)nextRound();else send("control",envelope("REMATCH_NO",peerId));
    }
    private void nextRound(){
        round++;matchId=UUID.randomUUID().toString();game=new Game();actions=new JSONArray();
        terminal=false;boardFinished=false;opponentTimedOut=false;endReason="";ready=false;syncing=false;rematchWaiting=false;deadline=0;turnDeadline=0;started=true;peerPly=-1;peerHash="";
        startMessage();save();listener.changed(true);
    }
    static void abandonSaved(Handler handler,SharedPreferences prefs,JSONObject saved,java.util.function.Consumer<Boolean> result){
        try{
            String room=saved.getString("room"),id=prefs.getString("clientId","");
            String payload=new JSONObject().put("type","RESIGN").put("sender",id).put("to",saved.getString("peerId"))
                    .put("matchId",saved.getString("matchId")).put("round",saved.optInt("round"))
                    .put("name",saved.optString("name","玩家")).toString();
            class Notice implements BrokerLink.Listener {
                final BrokerLink[] lines=new BrokerLink[BrokerLink.URLS.length];
                boolean done;int failures;
                void finish(boolean ok){
                    if(done)return;done=true;
                    if(ok)prefs.edit().remove(SAVE).apply();
                    result.accept(ok);
                    handler.postDelayed(()->{for(BrokerLink line:lines)if(line!=null)line.close();},400);
                }
                void failed(){if(!done&&++failures>=lines.length)finish(false);}
                public void connected(int line){
                    lines[line].sendConfirmed(BASE+room+"/control",payload,ok->{if(ok)finish(true);else failed();});
                }
                public void disconnected(int line){failed();}
                public void message(int line,String topic,String payload){}
                void start(){
                    for(int i=0;i<lines.length;i++){lines[i]=new BrokerLink(handler,i,new String[0],null,null,this);lines[i].start();}
                    handler.postDelayed(()->finish(false),10000);
                }
            }
            new Notice().start();
        }catch(Exception e){result.accept(false);}
    }
    void stop(boolean preserve){
        if(closed)return;
        if(preserve){if(!terminal)presence("away");save();}else clearSave();
        if(role==1&&!started)unlist();
        closed=true;handler.removeCallbacks(tick);
        for(BrokerLink link:links)if(link!=null)handler.postDelayed(link::close,400);
    }
}
