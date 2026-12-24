package com.jchuang1977.wallgo;

import android.os.Handler;
import org.json.JSONObject;
import java.util.*;

final class Lobby implements BrokerLink.Listener {
    private static final String BASE="wallgo/v1/lobby/";
    private static final long MAX_AGE=12000;
    interface Listener {
        void roomsChanged();
        void discovered(int line);
        void lineChanged();
    }
    static final class Room {
        final String code,name;
        final int line;
        long updated;
        Room(String code,String name,int line,long updated){this.code=code;this.name=name;this.line=line;this.updated=updated;}
    }
    private final Handler handler;
    private final Listener listener;
    private final BrokerLink[] links=new BrokerLink[BrokerLink.URLS.length];
    private final boolean[] online=new boolean[BrokerLink.URLS.length];
    private final Map<String,Room> rooms=new HashMap<>();
    private boolean closed;
    private final Runnable sweep=new Runnable(){public void run(){
        long now=System.currentTimeMillis();
        if(rooms.values().removeIf(r->now-r.updated>MAX_AGE))listener.roomsChanged();
        if(!closed)handler.postDelayed(this,3000);
    }};
    Lobby(Handler handler,Listener listener){this.handler=handler;this.listener=listener;}
    void connect(){for(int i=0;i<links.length;i++)start(i);handler.postDelayed(sweep,3000);}
    private void start(int line){
        if(closed)return;
        links[line]=new BrokerLink(handler,line,new String[]{BASE+"discover",BASE+"events"},null,null,this);
        links[line].start();
    }
    boolean online(int line){return line>=0&&line<online.length&&online[line];}
    boolean anyOnline(){for(boolean b:online)if(b)return true;return false;}
    public void connected(int line){
        online[line]=true;
        links[line].send(BASE+"discover","{}",false);
        listener.lineChanged();
    }
    public void disconnected(int line){
        online[line]=false;
        if(rooms.values().removeIf(r->r.line==line))listener.roomsChanged();
        listener.lineChanged();
        if(!closed)handler.postDelayed(()->start(line),4000);
    }
    public void message(int line,String topic,String payload){
        if(topic.equals(BASE+"discover")){listener.discovered(line);return;}
        if(!topic.equals(BASE+"events"))return;
        try {
            JSONObject m=new JSONObject(payload);
            String code=m.getString("roomId"), key=line+"/"+code;
            if(!code.matches("[0-9]{6}"))return;
            if(!m.optBoolean("open")){if(rooms.remove(key)!=null)listener.roomsChanged();return;}
            String name=m.optString("hostName","玩家");Room old=rooms.get(key);
            rooms.put(key,new Room(code,name,line,System.currentTimeMillis()));
            if(old==null||!old.name.equals(name))listener.roomsChanged();
        }catch(Exception ignored){}
    }
    void announce(int line,String code,String name,boolean open){
        if(!online(line))return;
        try{links[line].send(BASE+"events",new JSONObject().put("type","ROOM_STATUS").put("open",open)
                .put("roomId",code).put("hostName",name).put("brokerId",line).toString(),false);}catch(Exception ignored){}
    }
    List<Room> available(){
        long now=System.currentTimeMillis();List<Room> result=new ArrayList<>();
        for(Room r:rooms.values())if(now-r.updated<=MAX_AGE)result.add(r);
        result.sort((a,b)->{int c=a.name.compareTo(b.name);return c!=0?c:a.code.compareTo(b.code);});
        return result;
    }
    void close(){
        closed=true;handler.removeCallbacks(sweep);
        for(BrokerLink link:links)if(link!=null)link.close();
    }
}
