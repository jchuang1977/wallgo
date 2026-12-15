package com.example.wallgo;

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
    private int player=0, selected=-1, destination=-1;
    private TextView status;
    private Board board;
    private EditText roomInput;
    private boolean connected=false;
    private int mode=0; // 0 online, 1 local two-player, 2 computer
    private final Ai ai=new Ai();
    private final GameSounds sounds=new GameSounds();
    private boolean soundOn=true;
    private final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());

    @Override public void onCreate(Bundle b){super.onCreate(b);
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(1);layout.setPadding(16,18,16,16);layout.setBackgroundColor(0xffe9e1d6);
        TextView title=new TextView(this);title.setText("牆壁圍棋  Wall Go");title.setTextColor(0xff211b19);title.setTextSize(27);title.setTypeface(null,1);layout.addView(title);
        status=new TextView(this);status.setTextSize(16);status.setTextColor(0xff211b19);status.setPadding(14,10,14,10);status.setBackground(panel(0xfffaf7f1,12));layout.addView(status);
        LinearLayout controls=new LinearLayout(this);roomInput=new EditText(this);roomInput.setHint("6 碼房號");roomInput.setSingleLine();roomInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});controls.addView(roomInput,new LinearLayout.LayoutParams(0,-2,1));
        Button create=new Button(this);create.setText("建立");controls.addView(create);Button join=new Button(this);join.setText("加入");controls.addView(join);layout.addView(controls);styleButton(create,0xff2879ad);styleButton(join,0xff2879ad);
        LinearLayout localControls=new LinearLayout(this);
        Button local=new Button(this);local.setText("同機雙人");localControls.addView(local,new LinearLayout.LayoutParams(0,-2,1));styleButton(local,0xffe6a63e);
        Button computer=new Button(this);computer.setText("對戰 AI");localControls.addView(computer,new LinearLayout.LayoutParams(0,-2,1));styleButton(computer,0xffdf7141);layout.addView(localControls);
        Button soundButton=new Button(this);soundButton.setText("音效：開");styleButton(soundButton,0xff342c29);layout.addView(soundButton);soundButton.setOnClickListener(v->{soundOn=!soundOn;soundButton.setText(soundOn?"音效：開":"音效：關");});
        board=new Board();layout.addView(board,new LinearLayout.LayoutParams(-1,0,1));
        TextView help=new TextView(this);help.setText("先點棋子，再點灰點，最後點半透明的牆。放子順序：紅、藍、藍、紅。");help.setTextColor(0xff635a53);help.setTextSize(13);layout.addView(help);setContentView(layout);
        create.setOnClickListener(v->{String r=String.format(java.util.Locale.US,"%06d",random.nextInt(1000000));roomInput.setText(r);open(r,true);});
        join.setOnClickListener(v->{String r=roomInput.getText().toString().trim();if(r.matches("[0-9]{6}"))open(r,false);else status.setText("請輸入 6 碼房號");});refresh();
        local.setOnClickListener(v->startLocal(1));computer.setOnClickListener(v->startLocal(2));
    }
    private GradientDrawable panel(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius*getResources().getDisplayMetrics().density);return d;}
    private void styleButton(Button button,int color){button.setTextColor(Color.WHITE);button.setAllCaps(false);button.setTypeface(null,1);button.setBackground(panel(color,12));}
    private void playAction(boolean placement){if(!soundOn)return;if(placement)sounds.place();else{sounds.move();sounds.wall();}}
    private void startLocal(int chosenMode){close();mode=chosenMode;room="";session="";player=1;game=new Game();selected=-1;destination=-1;connected=false;refresh();}
    private void open(String r,boolean host){close();mode=0;room=r;player=host?1:2;game=new Game();session=host?UUID.randomUUID().toString():"";selected=-1;destination=-1;refresh();
        try {mqtt=new MqttAsyncClient("tcp://broker.emqx.io:1883", "wallgo-"+id+"-"+System.nanoTime(),new MqttDefaultFilePersistence(getFilesDir().getAbsolutePath()));
            mqtt.setCallback(new MqttCallbackExtended(){public void connectionLost(Throwable cause){runOnUiThread(()->{connected=false;refresh();});}public void connectComplete(boolean reconnect,String uri){if(reconnect)try{mqtt.subscribe(topic(),1);runOnUiThread(()->{connected=true;refresh();if(player==2)send("join",new JSONObject());});}catch(Exception e){error(e);}}public void deliveryComplete(IMqttDeliveryToken token){}public void messageArrived(String topic,MqttMessage msg){String payload=new String(msg.getPayload(),StandardCharsets.UTF_8);runOnUiThread(()->receive(payload));}});
            MqttConnectOptions options=new MqttConnectOptions();options.setAutomaticReconnect(true);options.setCleanSession(true);options.setConnectionTimeout(10);
            mqtt.connect(options,null,new IMqttActionListener(){public void onSuccess(IMqttToken t){try{mqtt.subscribe(topic(),1,null,new IMqttActionListener(){public void onSuccess(IMqttToken x){runOnUiThread(()->{connected=true;refresh();if(!host)send("join",new JSONObject());});}public void onFailure(IMqttToken x,Throwable e){error(e);}});}catch(Exception e){error(e);}}public void onFailure(IMqttToken t,Throwable e){error(e);}});
        }catch(Exception e){error(e);}
    }
    private String topic(){return "wallgo/v1/room/"+room;}
    private void send(String type,JSONObject body){try{if(mqtt==null||!mqtt.isConnected())return;body.put("type",type).put("sender",id).put("session",session);mqtt.publish(topic(),body.toString().getBytes(StandardCharsets.UTF_8),1,false);}catch(Exception e){error(e);}}
    private void receive(String payload){try{JSONObject m=new JSONObject(payload);if(id.equals(m.optString("sender")))return;String type=m.optString("type"),s=m.optString("session");
        if(player==1){if(type.equals("join")){JSONObject reply=new JSONObject();reply.put("state",game.json());send("state",reply);return;}if(!session.equals(s)||!type.equals("action")||game.owner()!=2)return;
            if(m.optInt("step",-1)!=game.step)return;
            boolean placement=m.optString("kind").equals("place");boolean ok=placement?game.place(m.optInt("at",-1)):game.move(m.optInt("from",-1),m.optInt("to",-1),m.optInt("edge",-1));
            if(ok){playAction(placement);JSONObject reply=new JSONObject();reply.put("state",game.json());send("state",reply);refresh();}
        }else if(type.equals("state")){Game incoming=Game.from(m.getJSONObject("state"));if(!session.isEmpty()&&!session.equals(s))return;if(session.isEmpty()||incoming.step>=game.step){if(incoming.step>game.step&&session.equals(s))playAction(game.phase==0);session=s;game=incoming;selected=-1;destination=-1;refresh();}}
    }catch(Exception ignored){}}
    private void action(JSONObject m){if(game.phase==2)return;
        if(mode!=0){if(mode==2&&game.owner()!=1)return;boolean placement=m.optString("kind").equals("place");boolean ok=placement?game.place(m.optInt("at",-1)):game.move(m.optInt("from",-1),m.optInt("to",-1),m.optInt("edge",-1));if(ok){playAction(placement);refresh();if(mode==2)scheduleAi();}return;}
        if(!connected||session.isEmpty()||game.owner()!=player)return;
        if(player==1){boolean placement=m.optString("kind").equals("place");boolean ok=placement?game.place(m.optInt("at",-1)):game.move(m.optInt("from",-1),m.optInt("to",-1),m.optInt("edge",-1));if(ok){playAction(placement);JSONObject state=new JSONObject();try{state.put("state",game.json());}catch(Exception ignored){}send("state",state);refresh();}}
        else {try{m.put("step",game.step);}catch(Exception ignored){}send("action",m);}
    }
    private void scheduleAi(){final Game current=game;handler.postDelayed(()->{if(mode!=2||game!=current||game.phase==2||game.owner()!=2)return;
        if(game.phase==0){int at=ai.placement(game);if(at>=0&&game.place(at))playAction(true);}else{int[] move=ai.move(game);if(move!=null&&game.move(move[0],move[1],move[2]))playAction(false);}
        refresh();if(game.phase!=2&&game.owner()==2)scheduleAi();},350);}
    private void refresh(){String label=mode==0?(room.isEmpty()?"建立房間或輸入房號加入":"房間 "+room+"｜"+(player==1?"紅方":"藍方")+"｜"+(connected?"已連線":"連線中／已斷線")):mode==1?"同機雙人":"對戰 AI｜你是紅方";
        if(mode!=0||!room.isEmpty())label+="\n"+(game.phase==2?"結束：紅 "+game.score[1]+"，藍 "+game.score[2]+"；"+(game.winner==0?"平手":game.winner==1?"紅方勝":"藍方勝"):game.phase==0?"放子：輪到"+(game.owner()==1?"紅":"藍"):"移動築牆：輪到"+(game.turn==1?"紅":"藍"));
        status.setText(label);board.invalidate();}
    private void error(Throwable e){runOnUiThread(()->{connected=false;String detail=e.getMessage();if(e instanceof MqttException){MqttException mqttError=(MqttException)e;detail="MQTT "+mqttError.getReasonCode();if(mqttError.getCause()!=null)detail+="："+mqttError.getCause().getMessage();}status.setText("連線失敗："+detail);});}
    private void close(){if(mqtt!=null)try{mqtt.disconnectForcibly();mqtt.close();}catch(Exception ignored){}mqtt=null;connected=false;}
    @Override protected void onDestroy(){close();sounds.close();super.onDestroy();}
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
        @Override public boolean onTouchEvent(android.view.MotionEvent e){if(e.getAction()!=1)return true;if(game.phase==2)return true;if(mode==0&&(!connected||session.isEmpty()||game.owner()!=player))return true;if(mode==2&&game.owner()!=1)return true;
            float x=(e.getX()-left)/cell,y=(e.getY()-top)/cell;int col=(int)Math.floor(x),row=(int)Math.floor(y);if(col<0||col>6||row<0||row>6)return true;int at=row*7+col;
            try{JSONObject a=new JSONObject();if(game.phase==0){a.put("kind","place").put("at",at);action(a);return true;}
                if(destination>=0){float dx=x-col,dy=y-row;int n;if(Math.min(Math.min(dx,1-dx),Math.min(dy,1-dy))>.28f){destination=-1;selected=-1;refresh();return true;}if(Math.min(dx,1-dx)<Math.min(dy,1-dy))n=dx<.5f?at-1:at+1;else n=dy<.5f?at-7:at+7;
                    if(at==destination&&n>=0&&n<49&&Game.wall(at,n)>=0){a.put("kind","move").put("from",selected).put("to",destination).put("edge",Game.wall(at,n));action(a);destination=-1;selected=-1;refresh();return true;}}
                if(game.cells[at]==game.owner()){selected=at;destination=-1;}else if(selected>=0&&game.reachable(selected).contains(at))destination=at;refresh();
            }catch(Exception ignored){}return true;}
    }
}
