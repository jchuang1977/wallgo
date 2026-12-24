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
import org.json.JSONObject;
import java.security.SecureRandom;

public class MainActivity extends Activity implements Lobby.Listener, OnlineSession.Listener {
    private final SecureRandom random=new SecureRandom();
    private Game game=new Game();
    private String room="";
    private String playerName="玩家", peerName="對手";
    private long awayDeadline=0;
    private TextView presence;
    private TextView turnClock;
    private android.content.SharedPreferences prefs;
    private int player=0, selected=-1, destination=-1;
    private TextView status;
    private TextView lobbyTitle;
    private LinearLayout lobbyList;
    private LinearLayout roomControls;
    private LinearLayout matchActions;
    private ScrollView lobbyScroll;
    private Lobby lobby;
    private OnlineSession online;
    private boolean onlineStarted;
    private Board board;
    private EditText roomInput;
    private boolean connected=false;
    private boolean publicRoom=false;
    private Button fullScreenButton;
    private Button leaveButton, surrenderButton, nextGameButton, inviteButton;
    private LinearLayout resumeBanner;
    private String lobbySignature="";
    private final Runnable expireBanner=()->{if(!isFinishing()&&!isDestroyed()&&online==null&&this.mode==0)renderResumeBanner();};
    private TextView titleView, helpText;
    private Button nameButton;
    private LinearLayout localControls, infoControls;
    private boolean fullscreen=false;
    private int round=0;
    private int mode=0; // 0 online, 1 local two-player, 2 computer
    private final Ai ai=new Ai();
    private final GameSounds sounds=new GameSounds();
    private boolean soundOn=true;
    private final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());

    @Override public void onCreate(Bundle b){super.onCreate(b);
        prefs=getSharedPreferences("wallgo",MODE_PRIVATE);playerName=prefs.getString("playerName","玩家");
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(1);layout.setPadding(16,18,16,16);layout.setBackgroundColor(0xffe9e1d6);
        titleView=new TextView(this);titleView.setText("牆壁圍棋  Wall Go");titleView.setTextColor(0xff211b19);titleView.setTextSize(27);titleView.setTypeface(null,1);layout.addView(titleView);
        nameButton=new Button(this);nameButton.setText("✎ 修改玩家名稱："+playerName);styleButton(nameButton,0xffb7791f);layout.addView(nameButton);nameButton.setOnClickListener(v->{EditText input=new EditText(this);input.setText(playerName.equals("玩家")?"":playerName);input.setSingleLine();new android.app.AlertDialog.Builder(this).setTitle("設定玩家名稱").setView(input).setPositiveButton("儲存",(d,w)->{String n=input.getText().toString().trim();if(!n.isEmpty()){playerName=n;prefs.edit().putString("playerName",n).apply();nameButton.setText("✎ 修改玩家名稱："+n);}}).setNegativeButton("取消",null).show();});
        status=new TextView(this);status.setTextSize(16);status.setTextColor(0xff211b19);status.setPadding(14,10,14,10);status.setBackground(panel(0xfffaf7f1,12));layout.addView(status);
        turnClock=new TextView(this);turnClock.setTextSize(15);turnClock.setTypeface(null,1);turnClock.setPadding(14,5,14,5);
        turnClock.setVisibility(View.GONE);layout.addView(turnClock);
        presence=new TextView(this);presence.setTextColor(0xffb35b16);presence.setTextSize(15);presence.setPadding(10,8,10,8);presence.setVisibility(View.GONE);layout.addView(presence);
        resumeBanner=new LinearLayout(this);resumeBanner.setOrientation(1);resumeBanner.setPadding(12,8,12,8);
        resumeBanner.setBackground(panel(0xffffdf91,12));resumeBanner.setVisibility(View.GONE);layout.addView(resumeBanner);
        roomControls=new LinearLayout(this);roomControls.setOrientation(1);roomInput=new EditText(this);roomInput.setHint("私人房六碼房號");roomInput.setSingleLine();roomInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});roomInput.setVisibility(View.GONE);roomControls.addView(roomInput,new LinearLayout.LayoutParams(-1,-2));
        Button create=new Button(this);create.setText("建立房間（選擇公開或私人）");roomControls.addView(create,new LinearLayout.LayoutParams(-1,-2));styleButton(create,0xff2879ad);Button join=new Button(this);join.setText("加入私人房");roomControls.addView(join,new LinearLayout.LayoutParams(-1,-2));styleButton(join,0xff176849);layout.addView(roomControls);
        matchActions=new LinearLayout(this);matchActions.setOrientation(0);leaveButton=new Button(this);leaveButton.setText("退出房間");styleButton(leaveButton,0xff625b56);matchActions.addView(leaveButton,new LinearLayout.LayoutParams(0,-2,1));fullScreenButton=new Button(this);fullScreenButton.setText("進入全螢幕");styleButton(fullScreenButton,0xff176849);matchActions.addView(fullScreenButton,new LinearLayout.LayoutParams(0,-2,1));surrenderButton=new Button(this);surrenderButton.setText("投降");styleButton(surrenderButton,0xffb33b35);matchActions.addView(surrenderButton,new LinearLayout.LayoutParams(0,-2,1));nextGameButton=new Button(this);nextGameButton.setText("下一局");styleButton(nextGameButton,0xff2879ad);matchActions.addView(nextGameButton,new LinearLayout.LayoutParams(0,-2,1));nextGameButton.setVisibility(View.GONE);matchActions.setVisibility(View.GONE);layout.addView(matchActions);leaveButton.setOnClickListener(v->confirmLeave());surrenderButton.setOnClickListener(v->confirmSurrender());fullScreenButton.setOnClickListener(v->toggleFullscreen());nextGameButton.setOnClickListener(v->requestNextGame());
        inviteButton=new Button(this);inviteButton.setText("分享房號");styleButton(inviteButton,0xff2879ad);
        matchActions.addView(inviteButton,new LinearLayout.LayoutParams(0,-2,1));inviteButton.setVisibility(View.GONE);
        inviteButton.setOnClickListener(v->shareRoom());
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
        lobby=new Lobby(handler,this);lobby.connect();renderResumeBanner();renderLobby();
    }
    private void renderLobby(){
        if(lobbyTitle==null||lobby==null)return;
        boolean visible=mode==0&&room.isEmpty()&&!fullscreen;
        lobbyTitle.setVisibility(visible?View.VISIBLE:View.GONE);lobbyScroll.setVisibility(visible?View.VISIBLE:View.GONE);
        if(!visible)return;
        java.util.List<Lobby.Room> rooms=lobby.available();StringBuilder signature=new StringBuilder(""+lobby.anyOnline());
        for(Lobby.Room r:rooms)signature.append('|').append(r.line).append('/').append(r.code).append('/').append(r.name);
        if(signature.toString().equals(lobbySignature))return;
        lobbySignature=signature.toString();lobbyTitle.setText("等待玩家的房間  "+rooms.size());lobbyList.removeAllViews();
        if(rooms.isEmpty()){TextView empty=new TextView(this);empty.setText(lobby.anyOnline()?"目前沒有缺人的房間":"正在連接線上大廳…");empty.setTextColor(0xff635a53);empty.setPadding(8,12,8,12);lobbyList.addView(empty);}
        for(Lobby.Room available:rooms){Button button=new Button(this);button.setText(available.name+" 的公開房   ·   參戰 →");styleButton(button,0xff2879ad);lobbyList.addView(button);button.setOnClickListener(v->open(available.code,false,true));}
    }
    public void roomsChanged(){renderLobby();}
    public void discovered(int line){if(online!=null)online.discovered(line);}
    public void lineChanged(){
        renderLobby();
        if(online!=null&&lobby!=null)for(int i=0;i<BrokerLink.URLS.length;i++)if(lobby.online(i))online.discovered(i);
    }
    private GradientDrawable panel(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius*getResources().getDisplayMetrics().density);return d;}
    private void styleButton(Button button,int color){button.setTextColor(Color.WHITE);button.setAllCaps(false);button.setTypeface(null,1);button.setBackground(panel(color,12));}
    private void showCreateRoomDialog(){android.widget.LinearLayout content=new android.widget.LinearLayout(this);content.setPadding(24,8,24,0);content.setOrientation(1);android.widget.RadioGroup types=new android.widget.RadioGroup(this);android.widget.RadioButton pub=new android.widget.RadioButton(this);pub.setText("公開房（列在房間清單）");pub.setId(View.generateViewId());android.widget.RadioButton priv=new android.widget.RadioButton(this);priv.setText("私人房（使用六位數房號）");priv.setId(View.generateViewId());types.addView(pub);types.addView(priv);types.check(pub.getId());content.addView(types);EditText code=new EditText(this);code.setHint("私人房六位數房號");code.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});content.addView(code);pub.setOnClickListener(v->code.setVisibility(View.GONE));priv.setOnClickListener(v->code.setVisibility(View.VISIBLE));code.setVisibility(View.GONE);new android.app.AlertDialog.Builder(this).setTitle("建立房間").setView(content).setNegativeButton("取消",null).setPositiveButton("建立",(d,w)->{boolean isPublic=types.getCheckedRadioButtonId()==pub.getId();String r=isPublic?String.format(java.util.Locale.US,"%06d",random.nextInt(1000000)):code.getText().toString().trim();if(r.matches("[0-9]{6}")){roomInput.setText(isPublic?"":r);open(r,true,isPublic);}else status.setText("私人房請輸入 6 位數房號");}).show();}
    private void showJoinPrivateDialog(){EditText code=new EditText(this);code.setHint("輸入 6 位數房號");code.setSingleLine(true);code.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});new android.app.AlertDialog.Builder(this).setTitle("加入私人房").setView(code).setNegativeButton("取消",null).setPositiveButton("加入",(d,w)->{String r=code.getText().toString().trim();if(r.matches("[0-9]{6}"))open(r,false);else status.setText("請輸入完整的 6 位數房號");}).show();}
    private void confirmLeave(){
        if(mode==0&&online!=null&&online.started()&&game.phase!=2){
            new android.app.AlertDialog.Builder(this).setTitle("返回大廳？")
                .setMessage("保留對局可在 90 秒內回到原房間。放棄會通知對手。")
                .setNegativeButton("繼續對局",null)
                .setNeutralButton("放棄對局",(d,w)->{if(online!=null)online.resign();returnLobby(false);})
                .setPositiveButton("保留並返回",(d,w)->returnLobby(true)).show();
        }else new android.app.AlertDialog.Builder(this).setTitle("退出房間？")
                .setNegativeButton("取消",null).setPositiveButton("退出",(d,w)->returnLobby(false)).show();
    }
    private void confirmSurrender(){
        new android.app.AlertDialog.Builder(this).setTitle("確定投降？").setMessage("本局將判定對手獲勝。")
            .setNegativeButton("取消",null).setPositiveButton("投降",(d,w)->{
                if(mode==0&&online!=null){online.resign();returnLobby(false);notice("已投降並返回大廳");}
                else if(game.phase!=2){game.phase=2;game.winner=game.owner()==1?2:1;refresh();}
            }).show();
    }
    private void requestNextGame(){
        if(game.phase!=2)return;
        if(mode==0&&online!=null)online.requestRematch();
        else {game=new Game();selected=-1;destination=-1;round++;refresh();}
    }
    private void shareRoom(){
        new android.app.AlertDialog.Builder(this).setTitle("私人房號").setMessage(room)
            .setNegativeButton("關閉",null)
            .setNeutralButton("複製",(d,w)->{
                android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Wall Go 房號",room));notice("房號已複製");
            }).setPositiveButton("分享",(d,w)->{
                android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_SEND);
                intent.setType("text/plain");intent.putExtra(android.content.Intent.EXTRA_TEXT,"一起玩 Wall Go，私人房號 "+room);
                startActivity(android.content.Intent.createChooser(intent,"分享房號"));
            }).show();
    }
    private void setFullscreen(boolean enabled){fullscreen=enabled;int flags=enabled?View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION:View.SYSTEM_UI_FLAG_VISIBLE;getWindow().getDecorView().setSystemUiVisibility(flags);fullScreenButton.setText(enabled?"退出全螢幕":"進入全螢幕");leaveButton.setVisibility(enabled?View.GONE:View.VISIBLE);titleView.setVisibility(enabled?View.GONE:View.VISIBLE);nameButton.setVisibility(enabled?View.GONE:View.VISIBLE);status.setVisibility(View.VISIBLE);status.setTextSize(enabled?14:16);status.setPadding(14,enabled?5:10,14,enabled?5:10);presence.setVisibility(awayDeadline>0?View.VISIBLE:View.GONE);roomControls.setVisibility(enabled?View.GONE:mode==0&&room.isEmpty()?View.VISIBLE:View.GONE);localControls.setVisibility(enabled?View.GONE:View.VISIBLE);infoControls.setVisibility(enabled?View.GONE:View.VISIBLE);lobbyTitle.setVisibility(enabled?View.GONE:mode==0&&room.isEmpty()?View.VISIBLE:View.GONE);lobbyScroll.setVisibility(enabled?View.GONE:mode==0&&room.isEmpty()?View.VISIBLE:View.GONE);helpText.setVisibility(enabled?View.GONE:View.VISIBLE);matchActions.setVisibility(mode!=0||!room.isEmpty()?View.VISIBLE:View.GONE);}
    private void toggleFullscreen(){setFullscreen(!fullscreen);refresh();}
    private void playAction(boolean placement){if(!soundOn)return;if(placement)sounds.place();else{sounds.move();sounds.wall();}}
    private void startLocal(int chosenMode){
        mode=chosenMode;room="";publicRoom=false;player=1;round=0;game=new Game();
        selected=-1;destination=-1;connected=false;setFullscreen(true);refresh();
    }
    private void open(String r,boolean host){open(r,host,false);}
    private void open(String r,boolean host,boolean isPublic){open(r,host,isPublic,null);}
    private void open(String r,boolean host,boolean isPublic,JSONObject saved){
        if(online!=null)return;
        mode=0;room=r;publicRoom=isPublic;player=host?1:2;selected=-1;destination=-1;awayDeadline=0;
        online=new OnlineSession(handler,prefs,lobby,this,r,playerName,isPublic,player,saved);
        game=online.game();round=online.round();onlineStarted=online.started();
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setRequestedOrientation(onlineStarted?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE:android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        setFullscreen(onlineStarted);renderResumeBanner();refresh();online.start();
    }
    private void returnLobby(boolean preserve){
        OnlineSession old=online;online=null;if(old!=null)old.stop(preserve);
        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        room="";publicRoom=false;connected=false;onlineStarted=false;mode=0;player=0;round=0;awayDeadline=0;game=new Game();
        selected=-1;destination=-1;onlineViewKey="";lobbySignature="";
        setFullscreen(false);
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        renderResumeBanner();refresh();
    }
    private String onlineViewKey="";
    public void changed(boolean boardChanged){
        if(online==null)return;
        game=online.game();connected=online.connected();peerName=online.peerName();
        player=online.role();round=online.round();awayDeadline=online.deadline();
        if(online.started()&&!onlineStarted){
            onlineStarted=true;
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
            setFullscreen(true);
        }
        String key=connected+"|"+online.lineName()+"|"+online.started()+"|"+online.ready()+"|"+peerName+"|"+game.phase;
        boolean update=boardChanged||!key.equals(onlineViewKey);
        onlineViewKey=key;
        if(boardChanged){selected=-1;destination=-1;}
        if(update)refresh();
        updatePresence();
        turnClockChanged();
    }
    public void turnClockChanged(){
        if(turnClock==null)return;
        if(online==null||!online.showTurnClock()){
            turnClock.setVisibility(View.GONE);return;
        }
        long seconds=(online.turnRemaining()+999)/1000;
        String text="每手剩餘 "+seconds+" 秒　｜　"+(game.owner()==player?"輪到您":"輪到對方");
        if(!text.contentEquals(turnClock.getText()))turnClock.setText(text);
        turnClock.setTextColor(seconds<=10?0xffb33b35:0xff176849);
        turnClock.setVisibility(View.VISIBLE);
    }
    private void updatePresence(){
        if(awayDeadline>0){
            long seconds=Math.max(0,(awayDeadline-System.currentTimeMillis()+999)/1000);
            presence.setText("⚠ 對手「"+peerName+"」暫離或連線中斷，剩餘 "+seconds+" 秒");
            presence.setVisibility(View.VISIBLE);
        }else presence.setVisibility(View.GONE);
    }
    public void notice(String message){android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_LONG).show();}
    public void returnedToLobby(String message){returnLobby(false);notice(message);}
    public void rematchRequested(){
        OnlineSession current=online;if(current==null)return;
        new android.app.AlertDialog.Builder(this).setTitle("對方想再來一局").setMessage("是否開始下一局？")
            .setNegativeButton("先不要",(d,w)->{if(online==current)current.answerRematch(false);})
            .setPositiveButton("開始下一局",(d,w)->{if(online==current)current.answerRematch(true);}).show();
    }
    private void action(JSONObject m){
        if(game.phase==2)return;
        if(mode==0){if(online!=null)online.act(m);return;}
        if(mode==2&&game.owner()!=1)return;
        boolean placement=m.optString("kind").equals("place");
        boolean ok=placement?game.place(m.optInt("at",-1)):game.move(m.optInt("from",-1),m.optInt("to",-1),m.optInt("edge",-1));
        if(ok){playAction(placement);refresh();if(mode==2)scheduleAi();}
    }
    private void scheduleAi(){final Game current=game;handler.postDelayed(()->{if(mode!=2||game!=current||game.phase==2||game.owner()!=2)return;
        if(game.phase==0){int at=ai.placement(game);if(at>=0&&game.place(at))playAction(true);}else{int[] move=ai.move(game);if(move!=null&&game.move(move[0],move[1],move[2]))playAction(false);}
        refresh();if(game.phase!=2&&game.owner()==2)scheduleAi();},350);}
    private void refresh(){
        String label;
        if(mode==0&&room.isEmpty())label="線上連網對戰";
        else if(mode==0){
            label=(publicRoom?"公開房":"私人房 "+room)+"｜"+(online==null?"連線中":online.lineName());
            if(online!=null&&!online.started())label+="｜等待玩家加入";
            if(online!=null&&online.started()&&!online.ready()&&game.phase!=2)label+="｜連線同步中";
            String red=player==1?playerName+"（您）":peerName+"（對方）";
            String blue=player==2?playerName+"（您）":online!=null&&online.started()?peerName+"（對方）":"等待玩家";
            label+="\n紅方："+red+"　藍方："+blue;
        }else label=mode==1?"同機雙人":"對戰 AI｜你是紅方";
        if(mode!=0||!room.isEmpty())label+="\n"+(game.phase==2?"結束：紅 "+game.score[1]+"，藍 "+game.score[2]+"；"+(game.winner==0?"平手":game.winner==1?"紅方勝":"藍方勝"):game.phase==0?"放子：輪到"+(game.owner()==1?"紅":"藍"):"移動築牆：輪到"+(game.turn==1?"紅":"藍"));
        if(mode==0&&online!=null&&!online.endReason().isEmpty())label+="\n"+online.endReason();
        status.setText(label);
        turnClockChanged();
        boolean opponent=mode!=0||online!=null&&online.started();
        surrenderButton.setVisibility(game.phase!=2&&opponent?View.VISIBLE:View.GONE);
        nextGameButton.setVisibility(game.phase==2&&opponent&&(mode!=0||online!=null&&online.canRematch())?View.VISIBLE:View.GONE);
        inviteButton.setVisibility(online!=null&&player==1&&publicRoom==false&&!online.started()?View.VISIBLE:View.GONE);
        roomControls.setVisibility(!fullscreen&&mode==0&&room.isEmpty()?View.VISIBLE:View.GONE);
        localControls.setVisibility(!fullscreen&&mode==0&&room.isEmpty()?View.VISIBLE:View.GONE);
        infoControls.setVisibility(!fullscreen&&mode==0&&room.isEmpty()?View.VISIBLE:View.GONE);
        matchActions.setVisibility(mode!=0||!room.isEmpty()?View.VISIBLE:View.GONE);
        if(resumeBanner!=null&&(!room.isEmpty()||mode!=0))resumeBanner.setVisibility(View.GONE);
        renderLobby();board.invalidate();
    }
    private void renderResumeBanner(){
        if(resumeBanner==null)return;
        handler.removeCallbacks(expireBanner);
        resumeBanner.removeAllViews();resumeBanner.setVisibility(View.GONE);
        if(online!=null||mode!=0)return;
        String raw=prefs.getString(OnlineSession.SAVE,"");if(raw.isEmpty())return;
        try{
            JSONObject saved=new JSONObject(raw);
            long remaining=OnlineSession.SAVE_AGE-(System.currentTimeMillis()-saved.getLong("updatedAt"));
            if(remaining<=0){prefs.edit().remove(OnlineSession.SAVE).apply();return;}
            handler.postDelayed(expireBanner,remaining);
            String code=saved.getString("room");
            TextView title=new TextView(this);title.setText("偵測到未結束對局 — 房號 "+code);title.setTextColor(0xff49320b);title.setTypeface(null,1);title.setTextSize(17);resumeBanner.addView(title);
            LinearLayout buttons=new LinearLayout(this);resumeBanner.addView(buttons);
            Button resume=new Button(this);resume.setText("回到原房間");styleButton(resume,0xff176849);buttons.addView(resume,new LinearLayout.LayoutParams(0,-2,1));
            Button abandon=new Button(this);abandon.setText("放棄");styleButton(abandon,0xffb33b35);buttons.addView(abandon,new LinearLayout.LayoutParams(0,-2,1));
            resume.setOnClickListener(v->open(code,saved.optInt("role",1)==1,saved.optBoolean("public"),saved));
            abandon.setOnClickListener(v->OnlineSession.abandonSaved(handler,prefs,saved,ok->{
                if(ok){renderResumeBanner();notice("已通知對手並清除存檔");}
                else notice("暫時無法通知對手，請稍後再試");
            }));
            resumeBanner.setVisibility(View.VISIBLE);
        }catch(Exception e){prefs.edit().remove(OnlineSession.SAVE).apply();}
    }
    @Override protected void onStart(){super.onStart();if(online!=null)online.foreground(true);}
    @Override public void onWindowFocusChanged(boolean hasFocus){super.onWindowFocusChanged(hasFocus);if(hasFocus&&fullscreen&&fullScreenButton!=null)setFullscreen(true);}
    @Override protected void onStop(){if(online!=null)online.foreground(false);super.onStop();}
    @Override public void onBackPressed(){
        if(fullscreen){setFullscreen(false);refresh();return;}
        if(mode!=0||!room.isEmpty()){confirmLeave();return;}
        super.onBackPressed();
    }
    @Override protected void onDestroy(){
        if(online!=null){online.stop(true);online=null;}
        handler.removeCallbacks(expireBanner);
        if(lobby!=null)lobby.close();sounds.close();super.onDestroy();
    }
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
        @Override public boolean onTouchEvent(android.view.MotionEvent e){if(e.getAction()!=1)return true;if(game.phase==2)return true;if(mode==0&&(online==null||!online.ready()||!connected||game.owner()!=player))return true;if(mode==2&&game.owner()!=1)return true;
            float x=(e.getX()-left)/cell,y=(e.getY()-top)/cell;int col=(int)Math.floor(x),row=(int)Math.floor(y);if(col<0||col>6||row<0||row>6)return true;int at=row*7+col;
            try{JSONObject a=new JSONObject();if(game.phase==0){a.put("kind","place").put("at",at);action(a);return true;}
                if(destination>=0){float dx=x-col,dy=y-row;int n;if(Math.min(Math.min(dx,1-dx),Math.min(dy,1-dy))>.28f){destination=-1;selected=-1;refresh();return true;}if(Math.min(dx,1-dx)<Math.min(dy,1-dy))n=dx<.5f?at-1:at+1;else n=dy<.5f?at-7:at+7;
                    if(at==destination&&n>=0&&n<49&&Game.wall(at,n)>=0){a.put("kind","move").put("from",selected).put("to",destination).put("edge",Game.wall(at,n));action(a);destination=-1;selected=-1;refresh();return true;}}
                if(at==selected&&game.reachable(selected).contains(at))destination=at;else if(game.cells[at]==game.owner()){selected=at;destination=-1;}else if(selected>=0&&game.reachable(selected).contains(at))destination=at;refresh();
            }catch(Exception ignored){}return true;}
    }
}
