package com.jchuang1977.wallgo;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MqttDefaultFilePersistence;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.UUID;

public class MainActivity extends Activity {
    private final SecureRandom random=new SecureRandom();
    private Game game=new Game();
    private MqttAsyncClient mqtt;
    private String room="", session="", id=UUID.randomUUID().toString();
    private String guestId="";
    private String playerName="玩家", peerName="對手";
    private String hostId="";
    private JSONObject resumeData;
    private long lastPeerAt=0, awayDeadline=0;
    private TextView presence;
    private android.content.SharedPreferences prefs;
    private int player=0, selected=-1, destination=-1;
    private TextView status;
    private TextView lobbyTitle;
    private LinearLayout lobbyList;
    private LinearLayout roomControls;
    private LinearLayout matchActions;
    private ScrollView lobbyScroll;
    private Lobby lobby;
    private Board board;
    private EditText roomInput;
    private boolean connected=false;
    private boolean publicRoom=false;
    private Button fullScreenButton;
    private Button leaveButton, surrenderButton, nextGameButton;
    private TextView titleView, helpText;
    private Button nameButton;
    private LinearLayout localControls, infoControls;
    private boolean fullscreen=false;
    private boolean leavePending=false;
    private int round=0;
    private int mode=0; // 0 online, 1 local two-player, 2 computer
    private final Ai ai=new Ai();
    private final GameSounds sounds=new GameSounds();
    private boolean soundOn=true;
    private final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable heartbeat=new Runnable(){public void run(){if(mode==0&&!room.isEmpty()&&connected){if(player==1&&guestId.isEmpty()&&publicRoom)lobby.publish(room,session,playerName,true);else if(!guestId.isEmpty()||player==2)sendPresence("online");handler.postDelayed(this,player==1&&guestId.isEmpty()?12000:4000);}}};
    private final Runnable timeoutCheck=new Runnable(){public void run(){if(mode==0&&!room.isEmpty()&&lastPeerAt>0&&game.phase!=2){long now=System.currentTimeMillis();if(awayDeadline==0&&now-lastPeerAt>=10000)awayDeadline=now+30000;if(awayDeadline>0){if(now>=awayDeadline){game.phase=2;game.winner=player;awayDeadline=0;clearSavedGame();refresh();}else{presence.setText("⚠️ 對手「"+peerName+"」暫時離開／連線中斷，等待返回中… 剩餘 "+((awayDeadline-now+999)/1000)+" 秒");presence.setVisibility(View.VISIBLE);}}}handler.postDelayed(this,1000);}};
    private final Runnable lobbySweep=new Runnable(){public void run(){renderLobby();handler.postDelayed(this,10000);}};

    @Override public void onCreate(Bundle b){super.onCreate(b);
        prefs=getSharedPreferences("wallgo",MODE_PRIVATE);playerName=prefs.getString("playerName","玩家");
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(1);layout.setPadding(16,18,16,16);layout.setBackgroundColor(0xffe9e1d6);
        titleView=new TextView(this);titleView.setText("牆壁圍棋  Wall Go");titleView.setTextColor(0xff211b19);titleView.setTextSize(27);titleView.setTypeface(null,1);layout.addView(titleView);
        nameButton=new Button(this);nameButton.setText("✎ 修改玩家名稱："+playerName);styleButton(nameButton,0xffb7791f);layout.addView(nameButton);nameButton.setOnClickListener(v->{EditText input=new EditText(this);input.setText(playerName.equals("玩家")?"":playerName);input.setSingleLine();new android.app.AlertDialog.Builder(this).setTitle("設定玩家名稱").setView(input).setPositiveButton("儲存",(d,w)->{String n=input.getText().toString().trim();if(!n.isEmpty()){playerName=n;prefs.edit().putString("playerName",n).apply();nameButton.setText("✎ 修改玩家名稱："+n);}}).setNegativeButton("取消",null).show();});
        status=new TextView(this);status.setTextSize(16);status.setTextColor(0xff211b19);status.setPadding(14,10,14,10);status.setBackground(panel(0xfffaf7f1,12));layout.addView(status);
        presence=new TextView(this);presence.setTextColor(0xffb35b16);presence.setTextSize(15);presence.setPadding(10,8,10,8);presence.setVisibility(View.GONE);layout.addView(presence);
        roomControls=new LinearLayout(this);roomControls.setOrientation(1);roomInput=new EditText(this);roomInput.setHint("私人房六碼房號");roomInput.setSingleLine();roomInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});roomInput.setVisibility(View.GONE);roomControls.addView(roomInput,new LinearLayout.LayoutParams(-1,-2));
        Button create=new Button(this);create.setText("建立房間（選擇公開或私人）");roomControls.addView(create,new LinearLayout.LayoutParams(-1,-2));styleButton(create,0xff2879ad);Button join=new Button(this);join.setText("加入私人房");roomControls.addView(join,new LinearLayout.LayoutParams(-1,-2));styleButton(join,0xff176849);layout.addView(roomControls);
        matchActions=new LinearLayout(this);matchActions.setOrientation(0);leaveButton=new Button(this);leaveButton.setText("退出房間");styleButton(leaveButton,0xff625b56);matchActions.addView(leaveButton,new LinearLayout.LayoutParams(0,-2,1));fullScreenButton=new Button(this);fullScreenButton.setText("進入全螢幕");styleButton(fullScreenButton,0xff176849);matchActions.addView(fullScreenButton,new LinearLayout.LayoutParams(0,-2,1));surrenderButton=new Button(this);surrenderButton.setText("投降");styleButton(surrenderButton,0xffb33b35);matchActions.addView(surrenderButton,new LinearLayout.LayoutParams(0,-2,1));nextGameButton=new Button(this);nextGameButton.setText("下一局");styleButton(nextGameButton,0xff2879ad);matchActions.addView(nextGameButton,new LinearLayout.LayoutParams(0,-2,1));nextGameButton.setVisibility(View.GONE);matchActions.setVisibility(View.GONE);layout.addView(matchActions);leaveButton.setOnClickListener(v->confirmLeave());surrenderButton.setOnClickListener(v->confirmSurrender());fullScreenButton.setOnClickListener(v->toggleFullscreen());nextGameButton.setOnClickListener(v->requestNextGame());
        localControls=new LinearLayout(this);
        Button local=new Button(this);local.setText("同機雙人");localControls.addView(local,new LinearLayout.LayoutParams(0,-2,1));styleButton(local,0xffe6a63e);
        Button computer=new Button(this);computer.setText("對戰 AI");localControls.addView(computer,new LinearLayout.LayoutParams(0,-2,1));styleButton(computer,0xffdf7141);layout.addView(localControls);
        infoControls=new LinearLayout(this);layout.addView(infoControls);
        Button soundButton=new Button(this);soundButton.setText("音效：開");styleButton(soundButton,0xff342c29);infoControls.addView(soundButton,new LinearLayout.LayoutParams(0,-2,1));soundButton.setOnClickListener(v->{soundOn=!soundOn;soundButton.setText(soundOn?"音效：開":"音效：關");});
        Button rulesButton=new Button(this);rulesButton.setText("規則說明");styleButton(rulesButton,0xff176849);infoControls.addView(rulesButton,new LinearLayout.LayoutParams(0,-2,1));rulesButton.setOnClickListener(v->startActivity(new android.content.Intent(this,RulesActivity.class)));
        lobbyTitle=new TextView(this);lobbyTitle.setTextSize(17);lobbyTitle.setTextColor(0xff211b19);lobbyTitle.setTypeface(null,1);layout.addView(lobbyTitle);
        lobbyScroll=new ScrollView(this);lobbyList=new LinearLayout(this);lobbyList.setOrientation(1);lobbyScroll.addView(lobbyList);layout.addView(lobbyScroll,new LinearLayout.LayoutParams(-1,(int)(150*getResources().getDisplayMetrics().density)));
        board=new Board();layout.addView(board,new LinearLayout.LayoutParams(-1,0,1));
        helpText=new TextView(this);helpText.setText("先點棋子，再點灰點，最後點半透明的牆。放子順序：紅、藍、藍、紅。");helpText.setTextColor(0xff635a53);helpText.setTextSize(13);layout.addView(helpText);setContentView(layout);
        create.setOnClickListener(v->showCreateRoomDialog());
        join.setOnClickListener(v->showJoinPrivateDialog());refresh();
        local.setOnClickListener(v->startLocal(1));computer.setOnClickListener(v->startLocal(2));
        lobby=new Lobby(this,this::renderLobby);lobby.connect();handler.postDelayed(lobbySweep,10000);handler.postDelayed(timeoutCheck,1000);restoreSavedGame();renderLobby();
    }
    private void renderLobby(){if(lobbyTitle==null||lobby==null)return;boolean visible=mode==0&&room.isEmpty()&&!fullscreen;lobbyTitle.setVisibility(visible?View.VISIBLE:View.GONE);lobbyScroll.setVisibility(visible?View.VISIBLE:View.GONE);if(!visible)return;
        java.util.List<Lobby.Room> rooms=lobby.available();lobbyTitle.setText("等待玩家的房間  "+rooms.size());lobbyList.removeAllViews();
        if(rooms.isEmpty()){TextView empty=new TextView(this);empty.setText(lobby.connected?"目前沒有缺人的房間":"正在連接房間大廳…");empty.setTextColor(0xff635a53);empty.setPadding(8,12,8,12);lobbyList.addView(empty);}
        for(Lobby.Room available:rooms){Button button=new Button(this);button.setText(available.name+" 的公開房   ·   缺 1 人  →");styleButton(button,0xff2879ad);lobbyList.addView(button);button.setOnClickListener(v->{roomInput.setText(available.code);open(available.code,false,true);});}
    }
    private GradientDrawable panel(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius*getResources().getDisplayMetrics().density);return d;}
    private void styleButton(Button button,int color){button.setTextColor(Color.WHITE);button.setAllCaps(false);button.setTypeface(null,1);button.setBackground(panel(color,12));}
    private void showCreateRoomDialog(){android.widget.LinearLayout content=new android.widget.LinearLayout(this);content.setPadding(24,8,24,0);content.setOrientation(1);android.widget.RadioGroup types=new android.widget.RadioGroup(this);android.widget.RadioButton pub=new android.widget.RadioButton(this);pub.setText("公開房（列在房間清單）");pub.setId(View.generateViewId());android.widget.RadioButton priv=new android.widget.RadioButton(this);priv.setText("私人房（使用六位數房號）");priv.setId(View.generateViewId());types.addView(pub);types.addView(priv);types.check(pub.getId());content.addView(types);EditText code=new EditText(this);code.setHint("私人房六位數房號");code.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});content.addView(code);pub.setOnClickListener(v->code.setVisibility(View.GONE));priv.setOnClickListener(v->code.setVisibility(View.VISIBLE));code.setVisibility(View.GONE);new android.app.AlertDialog.Builder(this).setTitle("建立房間").setView(content).setNegativeButton("取消",null).setPositiveButton("建立",(d,w)->{boolean isPublic=types.getCheckedRadioButtonId()==pub.getId();String r=isPublic?String.format(java.util.Locale.US,"%06d",random.nextInt(1000000)):code.getText().toString().trim();if(r.matches("[0-9]{6}")){roomInput.setText(isPublic?"":r);open(r,true,isPublic);}else status.setText("私人房請輸入 6 位數房號");}).show();}
    private void showJoinPrivateDialog(){EditText code=new EditText(this);code.setHint("輸入 6 位數房號");code.setSingleLine(true);code.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});new android.app.AlertDialog.Builder(this).setTitle("加入私人房").setView(code).setNegativeButton("取消",null).setPositiveButton("加入",(d,w)->{String r=code.getText().toString().trim();if(r.matches("[0-9]{6}"))open(r,false);else status.setText("請輸入完整的 6 位數房號");}).show();}
    private void confirmLeave(){new android.app.AlertDialog.Builder(this).setTitle("退出對局？").setMessage("你將離開目前房間。未結束對局存檔會清除。 ").setNegativeButton("繼續對局",null).setPositiveButton("退出",(d,w)->leaveMatch()).show();}
    private void leaveMatch(){if(leavePending)return;leavePending=true;leaveButton.setEnabled(false);if(mode==0&&!room.isEmpty()&&connected){try{send("leave",new JSONObject().put("name",playerName));}catch(Exception ignored){}if(player==1&&publicRoom&&lobby!=null)lobby.publish(room,session,playerName,false);MqttAsyncClient leaving=mqtt;mqtt=null;connected=false;handler.removeCallbacks(heartbeat);getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);handler.postDelayed(()->new Thread(()->disconnectClient(leaving),"wallgo-leave").start(),350);}else close();clearSavedGame();room="";session="";guestId="";hostId="";publicRoom=false;mode=0;game=new Game();leavePending=false;leaveButton.setEnabled(true);matchActions.setVisibility(View.GONE);setFullscreen(false);refresh();}
    private void confirmSurrender(){new android.app.AlertDialog.Builder(this).setTitle("確定投降？").setMessage("本局將判定對手獲勝。 ").setNegativeButton("取消",null).setPositiveButton("投降",(d,w)->surrender()).show();}
    private void surrender(){if(game.phase==2)return;if(mode==0)try{send("resign",new JSONObject().put("name",playerName));}catch(Exception ignored){}game.phase=2;game.winner=mode==0?3-player:game.owner()==1?2:1;clearSavedGame();refresh();if(mode==0&&player==1)sendState();}
    private void requestNextGame(){if(game.phase!=2)return;if(mode==0&&player==2){try{send("rematch",new JSONObject().put("name",playerName));android.widget.Toast.makeText(this,"已詢問房主是否開始下一局",android.widget.Toast.LENGTH_SHORT).show();}catch(Exception ignored){}return;}startNextRound();}
    private void startNextRound(){game=new Game();selected=-1;destination=-1;round++;if(mode==0){saveGame();sendState();}refresh();}
    private void setFullscreen(boolean enabled){fullscreen=enabled;int flags=enabled?View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION:View.SYSTEM_UI_FLAG_VISIBLE;getWindow().getDecorView().setSystemUiVisibility(flags);fullScreenButton.setText(enabled?"退出全螢幕":"進入全螢幕");leaveButton.setVisibility(enabled?View.GONE:View.VISIBLE);titleView.setVisibility(enabled?View.GONE:View.VISIBLE);nameButton.setVisibility(enabled?View.GONE:View.VISIBLE);status.setVisibility(View.VISIBLE);status.setTextSize(enabled?14:16);status.setPadding(14,enabled?5:10,14,enabled?5:10);presence.setVisibility(awayDeadline>0?View.VISIBLE:View.GONE);roomControls.setVisibility(enabled?View.GONE:mode==0&&room.isEmpty()?View.VISIBLE:View.GONE);localControls.setVisibility(enabled?View.GONE:View.VISIBLE);infoControls.setVisibility(enabled?View.GONE:View.VISIBLE);lobbyTitle.setVisibility(enabled?View.GONE:mode==0&&room.isEmpty()?View.VISIBLE:View.GONE);lobbyScroll.setVisibility(enabled?View.GONE:mode==0&&room.isEmpty()?View.VISIBLE:View.GONE);helpText.setVisibility(enabled?View.GONE:View.VISIBLE);matchActions.setVisibility(mode!=0||!room.isEmpty()?View.VISIBLE:View.GONE);}
    private void toggleFullscreen(){setFullscreen(!fullscreen);}
    private void playAction(boolean placement){if(!soundOn)return;if(placement)sounds.place();else{sounds.move();sounds.wall();}}
    private void startLocal(int chosenMode){close();mode=chosenMode;room="";publicRoom=false;session="";player=1;round=0;game=new Game();selected=-1;destination=-1;connected=false;setFullscreen(true);refresh();}
    private void open(String r,boolean host){open(r,host,false);}
    private void open(String r,boolean host,boolean isPublic){close();getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);mode=0;room=r;publicRoom=isPublic;player=host?1:2;round=0;guestId="";game=new Game();session=host?UUID.randomUUID().toString():"";if(resumeData!=null&&r.equals(resumeData.optString("room"))){session=resumeData.optString("session",session);round=resumeData.optInt("round",0);try{game=Game.from(resumeData.getJSONObject("state"));}catch(Exception ignored){}resumeData=null;}selected=-1;destination=-1;setFullscreen(true);refresh();
        saveGame();lastPeerAt=0;awayDeadline=0;
        try {mqtt=new MqttAsyncClient("tcp://broker.emqx.io:1883", "wallgo-"+id+"-"+System.nanoTime(),new MqttDefaultFilePersistence(getFilesDir().getAbsolutePath()));
            final MqttAsyncClient current=mqtt;
            mqtt.setCallback(new MqttCallbackExtended(){public void connectionLost(Throwable cause){runOnUiThread(()->{if(mqtt==current){connected=false;refresh();}});}public void connectComplete(boolean reconnect,String uri){if(reconnect&&mqtt==current)try{mqtt.subscribe(topic(),1);runOnUiThread(()->{if(mqtt==current){connected=true;refresh();if(player==2)sendJoin();startHeartbeat();}});}catch(Exception e){error(e);}}public void deliveryComplete(IMqttDeliveryToken token){}public void messageArrived(String topic,MqttMessage msg){String payload=new String(msg.getPayload(),StandardCharsets.UTF_8);runOnUiThread(()->{if(mqtt==current)receive(payload);});}});
            MqttConnectOptions options=new MqttConnectOptions();options.setAutomaticReconnect(true);options.setCleanSession(true);options.setConnectionTimeout(10);
            mqtt.connect(options,null,new IMqttActionListener(){public void onSuccess(IMqttToken t){if(mqtt!=current)return;try{mqtt.subscribe(topic(),1,null,new IMqttActionListener(){public void onSuccess(IMqttToken x){runOnUiThread(()->{if(mqtt==current){connected=true;refresh();if(!host)sendJoin();startHeartbeat();}});}public void onFailure(IMqttToken x,Throwable e){error(e);}});}catch(Exception e){error(e);}}public void onFailure(IMqttToken t,Throwable e){error(e);}});
        }catch(Exception e){error(e);}
    }
    private void startHeartbeat(){handler.removeCallbacks(heartbeat);handler.post(heartbeat);}
    private void sendJoin(){try{send("join",new JSONObject().put("name",playerName));}catch(Exception ignored){}}
    private String topic(){return "wallgo/v1/room/"+room;}
    private void send(String type,JSONObject body){try{if(mqtt==null||!mqtt.isConnected())return;body.put("type",type).put("sender",id).put("session",session);mqtt.publish(topic(),body.toString().getBytes(StandardCharsets.UTF_8),1,false);}catch(Exception e){error(e);}}
    private void receive(String payload){try{JSONObject m=new JSONObject(payload);if(id.equals(m.optString("sender")))return;String type=m.optString("type"),s=m.optString("session");String sender=m.optString("sender");
        if(type.equals("away")||type.equals("online")){if(player==1&&sender.equals(guestId)||player==2&&sender.equals(hostId)){lastPeerAt=System.currentTimeMillis();if(type.equals("online")){peerName=m.optString("name",peerName);awayDeadline=0;presence.setVisibility(View.GONE);if(player==1)sendState();}else{awayDeadline=System.currentTimeMillis()+30000;presence.setTextColor(0xffc56b15);presence.setVisibility(View.VISIBLE);}refresh();}return;}
        if(type.equals("leave")){if(player==1&&sender.equals(guestId)){guestId="";lastPeerAt=0;peerName="等待玩家";if(publicRoom)lobby.publish(room,session,playerName,true);refresh();}else if(player==2&&sender.equals(hostId)){clearSavedGame();close();room="";session="";mode=0;roomControls.setVisibility(View.VISIBLE);matchActions.setVisibility(View.GONE);fullScreenButton.setVisibility(View.GONE);setFullscreen(false);refresh();status.setText("房主已退出房間");}return;}
        if(type.equals("resign")){boolean peer=player==1&&sender.equals(guestId)||player==2&&sender.equals(hostId);if(peer&&session.equals(s)){game.phase=2;game.winner=player;clearSavedGame();refresh();if(player==1)sendState();}return;}
        if(type.equals("rematch")){if(player==1&&sender.equals(guestId)&&session.equals(s)&&game.phase==2)new android.app.AlertDialog.Builder(this).setTitle("對方想再來一局").setMessage("是否開始下一局？").setNegativeButton("先不要",(d,w)->{try{send("rematch_declined",new JSONObject());}catch(Exception ignored){}}).setPositiveButton("開始下一局",(d,w)->startNextRound()).show();return;}
        if(type.equals("rematch_declined")){if(player==2&&sender.equals(hostId))android.widget.Toast.makeText(this,"房主暫時不開始下一局",android.widget.Toast.LENGTH_SHORT).show();return;}
        if(player==1){if(type.equals("join")){if(!session.equals(s)&&!s.isEmpty())return;String joinName=m.optString("name","玩家");if(sender.isEmpty())return;if(guestId.isEmpty()){guestId=sender;peerName=joinName;lastPeerAt=System.currentTimeMillis();lobby.publish(room,session,playerName,false);refresh();}if(guestId.equals(sender)){lastPeerAt=System.currentTimeMillis();sendState();}else send("full",new JSONObject().put("to",sender));return;}if(!session.equals(s)||!type.equals("action")||!guestId.equals(sender)||game.owner()!=2)return;
            if(m.optInt("step",-1)!=game.step)return;
            boolean placement=m.optString("kind").equals("place");boolean ok=placement?game.place(m.optInt("at",-1)):game.move(m.optInt("from",-1),m.optInt("to",-1),m.optInt("edge",-1));
            if(ok){lastPeerAt=System.currentTimeMillis();playAction(placement);sendState();saveGame();refresh();}
        }else if(type.equals("full")&&id.equals(m.optString("to"))){close();room="";session="";refresh();status.setText("房間已滿，請從缺人清單選擇其他房間");}
        else if(type.equals("state")&&id.equals(m.optString("to"))){Game incoming=Game.from(m.getJSONObject("state"));if(!session.isEmpty()&&!session.equals(s))return;int incomingRound=m.optInt("round",round);if(incomingRound>round||incomingRound==round&&(session.isEmpty()||incoming.step>=game.step)){hostId=sender;lastPeerAt=System.currentTimeMillis();peerName=m.optString("name",peerName);awayDeadline=0;presence.setVisibility(View.GONE);if(incomingRound==round&&incoming.step>game.step&&session.equals(s))playAction(game.phase==0);session=s;round=incomingRound;game=incoming;selected=-1;destination=-1;saveGame();refresh();}}
    }catch(Exception ignored){}}
    private void sendState(){try{JSONObject reply=new JSONObject();reply.put("state",game.json()).put("to",guestId).put("name",playerName).put("round",round);send("state",reply);}catch(Exception ignored){}}
    private void action(JSONObject m){if(game.phase==2)return;
        if(mode!=0){if(mode==2&&game.owner()!=1)return;boolean placement=m.optString("kind").equals("place");boolean ok=placement?game.place(m.optInt("at",-1)):game.move(m.optInt("from",-1),m.optInt("to",-1),m.optInt("edge",-1));if(ok){playAction(placement);refresh();if(mode==2)scheduleAi();}return;}
        if(!connected||session.isEmpty()||game.owner()!=player)return;
        if(player==1){boolean placement=m.optString("kind").equals("place");boolean ok=placement?game.place(m.optInt("at",-1)):game.move(m.optInt("from",-1),m.optInt("to",-1),m.optInt("edge",-1));if(ok){playAction(placement);sendState();saveGame();refresh();}}
        else {try{m.put("step",game.step);}catch(Exception ignored){}send("action",m);}
    }
    private void scheduleAi(){final Game current=game;handler.postDelayed(()->{if(mode!=2||game!=current||game.phase==2||game.owner()!=2)return;
        if(game.phase==0){int at=ai.placement(game);if(at>=0&&game.place(at))playAction(true);}else{int[] move=ai.move(game);if(move!=null&&game.move(move[0],move[1],move[2]))playAction(false);}
        refresh();if(game.phase!=2&&game.owner()==2)scheduleAi();},350);}
    private void refresh(){String label=mode==0?(room.isEmpty()?"建立公開房或輸入私人房號加入":(publicRoom?"公開房":"私人房 "+room)+"｜"+(connected?"已連線":"連線中／已斷線")):mode==1?"同機雙人":"對戰 AI｜你是紅方";
        if(mode==0&&!room.isEmpty()){String red=player==1?playerName+"（您）":peerName+"（對方）";String blue=player==2?playerName+"（您）":(guestId.isEmpty()?"等待玩家":peerName+"（對方）");label+="\n紅方："+red+"　藍方："+blue;}
        if(mode==0&&player==1&&connected&&guestId.isEmpty()&&!room.isEmpty())label+="｜等待玩家加入";
        if(mode!=0||!room.isEmpty())label+="\n"+(game.phase==2?"結束：紅 "+game.score[1]+"，藍 "+game.score[2]+"；"+(game.winner==0?"平手":game.winner==1?"紅方勝":"藍方勝"):game.phase==0?"放子：輪到"+(game.owner()==1?"紅":"藍"):"移動築牆：輪到"+(game.turn==1?"紅":"藍"));
        status.setText(label);boolean opponentJoined=mode!=0||(player==1?!guestId.isEmpty():!hostId.isEmpty());surrenderButton.setVisibility(game.phase!=2&&opponentJoined?View.VISIBLE:View.GONE);nextGameButton.setVisibility(game.phase==2&&opponentJoined?View.VISIBLE:View.GONE);if(roomControls!=null)roomControls.setVisibility(!fullscreen&&mode==0&&room.isEmpty()?View.VISIBLE:View.GONE);if(matchActions!=null)matchActions.setVisibility(mode!=0||!room.isEmpty()?View.VISIBLE:View.GONE);renderLobby();board.invalidate();}
    private void error(Throwable e){runOnUiThread(()->{connected=false;String detail=e.getMessage();if(e instanceof MqttException){MqttException mqttError=(MqttException)e;detail="MQTT "+mqttError.getReasonCode();if(mqttError.getCause()!=null)detail+="："+mqttError.getCause().getMessage();}status.setText("連線失敗："+detail);});}
    private void close(){handler.removeCallbacks(heartbeat);getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);if(mode==0&&publicRoom&&player==1&&!room.isEmpty()&&guestId.isEmpty()&&lobby!=null)lobby.publish(room,session,playerName,false);disconnectClient(mqtt);mqtt=null;connected=false;}
    private void disconnectClient(MqttAsyncClient client){if(client!=null)try{client.disconnectForcibly();client.close();}catch(Exception ignored){}}
    private void sendPresence(String type){try{send(type,new JSONObject().put("name",playerName));}catch(Exception ignored){}}
    private void saveGame(){if(mode==0&&!room.isEmpty()&&!session.isEmpty())try{prefs.edit().putString("savedGame",new JSONObject().put("room",room).put("session",session).put("player",player).put("step",game.step).put("round",round).put("public",publicRoom).put("state",game.json()).toString()).apply();}catch(Exception ignored){}}
    private void clearSavedGame(){if(prefs!=null)prefs.edit().remove("savedGame").apply();}
    private void restoreSavedGame(){String saved=prefs.getString("savedGame","");if(saved.isEmpty())return;try{JSONObject data=new JSONObject(saved);String oldRoom=data.getString("room");new android.app.AlertDialog.Builder(this).setTitle("偵測到未結束對局 — 房號 "+oldRoom).setPositiveButton("回到原房間",(d,w)->{resumeData=data;open(oldRoom,data.optInt("player",1)==1,data.optBoolean("public",false));}).setNegativeButton("放棄",(d,w)->clearSavedGame()).show();}catch(Exception ignored){clearSavedGame();}}
    @Override protected void onPause(){if(mode==0&&!room.isEmpty()&&connected)sendPresence("away");super.onPause();}
    @Override protected void onResume(){super.onResume();if(mode==0&&!room.isEmpty()&&connected)sendPresence("online");}
    @Override public void onBackPressed(){if(fullscreen){setFullscreen(false);return;}if(mode!=0||!room.isEmpty()){confirmLeave();return;}super.onBackPressed();}
    @Override protected void onDestroy(){close();handler.removeCallbacks(lobbySweep);if(lobby!=null)lobby.close();sounds.close();super.onDestroy();}
    private class Board extends View {
        Paint p=new Paint(3);float cell,left,top;
        Board(){super(MainActivity.this);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);c.drawColor(0xffe9e1d6);cell=Math.min((getWidth()-24)/7f,(getHeight()-24)/7f);left=(getWidth()-cell*7)/2;top=(getHeight()-cell*7)/2;
            p.setStyle(Paint.Style.FILL);p.setColor(0xfffaf7f1);c.drawRoundRect(new RectF(left,top,left+cell*7,top+cell*7),12,12,p);
            p.setColor(0xffd6d1ca);p.setStrokeWidth(Math.max(1,cell*.018f));for(int i=1;i<7;i++){float x=left+i*cell,y=top+i*cell;c.drawLine(x,top,x,top+7*cell,p);c.drawLine(left,y,left+7*cell,y,p);}
            for(int i=0;i<49;i++){int row=i/7,col=i%7;float x=left+(col+.5f)*cell,y=top+(row+.5f)*cell;
                if(selected==i||destination==i){p.setColor(selected==i?0xffffe7aa:0xffd9ebd8);c.drawRect(left+col*cell+2,top+row*cell+2,left+(col+1)*cell-2,top+(row+1)*cell-2,p);}
                if(game.cells[i]!=0){p.setColor(game.cells[i]==1?0xffcc4241:0xff287bb5);c.drawCircle(x,y,cell*.29f,p);}
                else if(game.phase==0||selected>=0&&game.reachable(selected).contains(i)){p.setColor(0xffc9c7c1);c.drawCircle(x,y,cell*.11f,p);}
            }
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(5,cell*.075f));p.setColor(0xff39322e);c.drawRoundRect(new RectF(left,top,left+cell*7,top+cell*7),12,12,p);p.setStyle(Paint.Style.FILL);p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(5,cell*.085f));for(int i=0;i<84;i++)if(game.walls[i]){p.setColor(game.wallOwners[i]==1?0xffcc4241:game.wallOwners[i]==2?0xff287bb5:0xff584c3c);drawWall(c,i);}
            if(destination>=0){p.setColor(game.owner()==1?0x88cc4241:0x88287bb5);p.setStrokeWidth(Math.max(5,cell*.075f));for(int n:Game.neighbors(destination)){int edge=Game.wall(destination,n);if(!game.walls[edge])drawWall(c,edge);}}
        }
        void drawWall(Canvas c,int edge){if(edge<42){int r=edge/7,col=edge%7;float y=top+(r+1)*cell;c.drawLine(left+col*cell,y,left+(col+1)*cell,y,p);}else{int k=edge-42,r=k/6,col=k%6;float x=left+(col+1)*cell;c.drawLine(x,top+r*cell,x,top+(r+1)*cell,p);}}
        @Override public boolean onTouchEvent(android.view.MotionEvent e){if(e.getAction()!=1)return true;if(game.phase==2)return true;if(mode==0&&(!connected||session.isEmpty()||game.owner()!=player||player==1&&guestId.isEmpty()))return true;if(mode==2&&game.owner()!=1)return true;
            float x=(e.getX()-left)/cell,y=(e.getY()-top)/cell;int col=(int)Math.floor(x),row=(int)Math.floor(y);if(col<0||col>6||row<0||row>6)return true;int at=row*7+col;
            try{JSONObject a=new JSONObject();if(game.phase==0){a.put("kind","place").put("at",at);action(a);return true;}
                if(destination>=0){float dx=x-col,dy=y-row;int n;if(Math.min(Math.min(dx,1-dx),Math.min(dy,1-dy))>.28f){destination=-1;selected=-1;refresh();return true;}if(Math.min(dx,1-dx)<Math.min(dy,1-dy))n=dx<.5f?at-1:at+1;else n=dy<.5f?at-7:at+7;
                    if(at==destination&&n>=0&&n<49&&Game.wall(at,n)>=0){a.put("kind","move").put("from",selected).put("to",destination).put("edge",Game.wall(at,n));action(a);destination=-1;selected=-1;refresh();return true;}}
                if(game.cells[at]==game.owner()){selected=at;destination=-1;}else if(selected>=0&&game.reachable(selected).contains(at))destination=at;refresh();
            }catch(Exception ignored){}return true;}
    }
}
