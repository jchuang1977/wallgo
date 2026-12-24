package com.jchuang1977.wallgo;

import android.os.Handler;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** One asynchronous connection to a game line. Callbacks run on the main thread. */
final class BrokerLink {
    static final String[] URLS={"wss://broker.emqx.io:8084/mqtt","wss://test.mosquitto.org:8081/mqtt"};
    static final String[] NAMES={"對戰主線路","備用線路"};
    interface Listener {
        void connected(int line);
        void message(int line,String topic,String payload);
        void disconnected(int line);
    }
    private final Handler handler;
    private final Listener listener;
    final int line;
    private final String[] subscriptions;
    private final String willTopic, willPayload;
    private MqttAsyncClient client;
    private boolean live, closed;
    private final Runnable timeout=()->failed();

    BrokerLink(Handler handler,int line,String[] subscriptions,String willTopic,String willPayload,Listener listener) {
        this.handler=handler;this.line=line;this.subscriptions=subscriptions;
        this.willTopic=willTopic;this.willPayload=willPayload;this.listener=listener;
    }
    void start() {
        if(closed)return;
        try {
            MqttAsyncClient current=new MqttAsyncClient(URLS[line],"wg"+UUID.randomUUID().toString().replace("-","").substring(0,20),new MemoryPersistence());
            client=current;
            current.setCallback(new MqttCallback() {
                public void connectionLost(Throwable cause) { handler.post(()->{if(client==current)failed();}); }
                public void messageArrived(String topic,MqttMessage message) {
                    String payload=new String(message.getPayload(),StandardCharsets.UTF_8);
                    handler.post(()->{if(client==current&&!closed)listener.message(line,topic,payload);});
                }
                public void deliveryComplete(IMqttDeliveryToken token) {}
            });
            MqttConnectOptions options=new MqttConnectOptions();
            options.setCleanSession(true);options.setConnectionTimeout(6);options.setKeepAliveInterval(8);
            if(willTopic!=null)options.setWill(willTopic,willPayload.getBytes(StandardCharsets.UTF_8),1,true);
            handler.postDelayed(timeout,6500);
            current.connect(options,null,new IMqttActionListener() {
                public void onSuccess(IMqttToken token) { handler.post(()->subscribe(current)); }
                public void onFailure(IMqttToken token,Throwable error) { handler.post(()->{if(client==current)failed();}); }
            });
        } catch(Exception e) { failed(); }
    }
    private void subscribe(MqttAsyncClient current) {
        if(client!=current||closed)return;
        try {
            if(subscriptions.length==0){ready(current);return;}
            int[] qos=new int[subscriptions.length];java.util.Arrays.fill(qos,1);
            current.subscribe(subscriptions,qos,null,new IMqttActionListener() {
                public void onSuccess(IMqttToken token) { handler.post(()->ready(current)); }
                public void onFailure(IMqttToken token,Throwable error) { handler.post(()->{if(client==current)failed();}); }
            });
        } catch(Exception e) { if(client==current)failed(); }
    }
    private void ready(MqttAsyncClient current) {
        if(client!=current||closed)return;
        handler.removeCallbacks(timeout);live=true;listener.connected(line);
    }
    boolean send(String topic,String payload,boolean retained) {
        if(!live||client==null)return false;
        try {client.publish(topic,payload.getBytes(StandardCharsets.UTF_8),1,retained);return true;}
        catch(Exception e){return false;}
    }
    void sendConfirmed(String topic,String payload,java.util.function.Consumer<Boolean> result) {
        if(!live||client==null){result.accept(false);return;}
        try{
            client.publish(topic,payload.getBytes(StandardCharsets.UTF_8),1,false,null,new IMqttActionListener(){
                public void onSuccess(IMqttToken token){handler.post(()->result.accept(true));}
                public void onFailure(IMqttToken token,Throwable error){handler.post(()->result.accept(false));}
            });
        }catch(Exception e){result.accept(false);}
    }
    private void failed() {
        if(closed)return;
        close();listener.disconnected(line);
    }
    void close() {
        if(closed)return;
        closed=true;live=false;handler.removeCallbacks(timeout);
        MqttAsyncClient old=client;client=null;
        if(old!=null)new Thread(()->{
            try{if(old.isConnected())old.disconnect(1500).waitForCompletion(2500);}catch(Exception ignored){}
            try{old.close();}catch(Exception ignored){}
        },"wallgo-line-close").start();
    }
}
