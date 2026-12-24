package com.jchuang1977.wallgo;

import android.app.Activity;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MqttDefaultFilePersistence;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class Lobby {
    static final long MAX_AGE_MS = 45000;
    private static final String TOPIC = "wallgo/v1/lobby/";
    private final Activity activity;
    private final Runnable changed;
    private final Map<String, Room> rooms = new HashMap<>();
    private MqttAsyncClient client;
    boolean connected;

    static final class Room {
        final String code, session, name;
        final long updated;
        Room(String code, String session, String name, long updated) { this.code=code; this.session=session; this.name=name; this.updated=updated; }
    }

    Lobby(Activity activity, Runnable changed) { this.activity=activity; this.changed=changed; }
    void connect() {
        try {
            client=new MqttAsyncClient("tcp://broker.emqx.io:1883", "wallgo-lobby-"+UUID.randomUUID(), new MqttDefaultFilePersistence(activity.getFilesDir().getAbsolutePath()));
            client.setCallback(new MqttCallbackExtended() {
                public void connectionLost(Throwable cause) { activity.runOnUiThread(()->{connected=false;changed.run();}); }
                public void connectComplete(boolean reconnect,String uri) { if(reconnect) subscribe(); }
                public void deliveryComplete(IMqttDeliveryToken token) {}
                public void messageArrived(String topic,MqttMessage message) { activity.runOnUiThread(()->receive(topic,message.getPayload())); }
            });
            MqttConnectOptions options=new MqttConnectOptions();options.setAutomaticReconnect(true);options.setCleanSession(true);options.setConnectionTimeout(10);
            client.connect(options,null,new IMqttActionListener() {
                public void onSuccess(IMqttToken token) { subscribe(); }
                public void onFailure(IMqttToken token,Throwable error) { activity.runOnUiThread(()->{connected=false;changed.run();}); }
            });
        } catch(Exception ignored) { connected=false;changed.run(); }
    }
    private void subscribe() {
        try { client.subscribe(TOPIC+"+",1,null,new IMqttActionListener() {
            public void onSuccess(IMqttToken token) { activity.runOnUiThread(()->{connected=true;changed.run();}); }
            public void onFailure(IMqttToken token,Throwable error) { activity.runOnUiThread(()->{connected=false;changed.run();}); }
        }); } catch(Exception ignored) { activity.runOnUiThread(()->{connected=false;changed.run();}); }
    }
    private void receive(String topic,byte[] payload) {
        if(!topic.startsWith(TOPIC))return;
        String code=topic.substring(TOPIC.length());if(!code.matches("[0-9]{6}"))return;
        if(payload.length==0){rooms.remove(code);changed.run();return;}
        try {JSONObject json=new JSONObject(new String(payload,StandardCharsets.UTF_8));String session=json.getString("session");String name=json.optString("name","玩家");long updated=json.getLong("updated");long age=System.currentTimeMillis()-updated;
            if(!session.isEmpty()&&age>=-30000&&age<MAX_AGE_MS)rooms.put(code,new Room(code,session,name,updated));
            else rooms.remove(code);
        }catch(Exception ignored) {rooms.remove(code);}changed.run();
    }
    List<Room> available() {
        long now=System.currentTimeMillis();List<Room> result=new ArrayList<>();
        for(Room room:rooms.values())if(now-room.updated<MAX_AGE_MS)result.add(room);
        java.util.Collections.sort(result,(a,b)->Long.compare(b.updated,a.updated));return result;
    }
    boolean publish(String code,String session,String name,boolean open) {
        try {if(client==null||!client.isConnected())return false;
            byte[] data=open?new JSONObject().put("session",session).put("name",name).put("updated",System.currentTimeMillis()).toString().getBytes(StandardCharsets.UTF_8):new byte[0];
            client.publish(TOPIC+code,data,1,true);return true;
        }catch(Exception ignored){return false;}
    }
    void close() {if(client!=null)try{client.disconnectForcibly();client.close();}catch(Exception ignored){}connected=false;}
}
