package com.jchuang1977.wallgo;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

final class Game {
    final int[] cells = new int[49];
    final boolean[] walls = new boolean[84]; // 0..41 horizontal, 42..83 vertical
    final int[] wallOwners = new int[84]; // visual owner; walls still block both players
    int step = 0;
    int phase = 0; // 0 placement, 1 play, 2 finished
    int turn = 1;
    int winner = 0;
    final int[] score = new int[3];
    final int[] largest = new int[3];

    Game() { cells[8] = 1; cells[40] = 1; cells[12] = 2; cells[36] = 2; }
    int owner() { return phase == 0 ? new int[]{1,2,2,1}[step] : turn; }
    static int wall(int a, int b) {
        if (Math.abs(a / 7 - b / 7) + Math.abs(a % 7 - b % 7) != 1) return -1;
        if (a / 7 != b / 7) return Math.min(a,b);
        return 42 + a / 7 * 6 + Math.min(a % 7,b % 7);
    }
    List<Integer> reachable(int start) {
        int[] distance = new int[49];
        java.util.Arrays.fill(distance, -1);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(start); distance[start] = 0;
        while (!queue.isEmpty()) {
            int at = queue.remove();
            if (distance[at] == 2) continue;
            for (int next : neighbors(at)) {
                int edge = wall(at,next);
                if (!walls[edge] && cells[next] == 0 && distance[next] == -1) {
                    distance[next] = distance[at] + 1; queue.add(next);
                }
            }
        }
        List<Integer> result = new ArrayList<>();
        for (int i=0;i<49;i++) if (distance[i] > 0) result.add(i);
        if (!result.isEmpty()) result.add(start);
        return result;
    }
    static List<Integer> neighbors(int at) {
        List<Integer> n = new ArrayList<>(4);
        if (at / 7 > 0) n.add(at-7);
        if (at / 7 < 6) n.add(at+7);
        if (at % 7 > 0) n.add(at-1);
        if (at % 7 < 6) n.add(at+1);
        return n;
    }
    boolean place(int at) {
        if (phase != 0 || at < 0 || at >= 49 || cells[at] != 0) return false;
        cells[at] = owner(); step++;
        if (step == 4) { phase = 1; turn = 1; } return true;
    }
    boolean move(int from,int to,int edge) {
        if (phase != 1 || from<0 || from>=49 || to<0 || to>=49 || edge<0 || edge>=84 || cells[from]!=turn || !reachable(from).contains(to)) return false;
        boolean adjacent = false;
        for (int n : neighbors(to)) if (wall(to,n)==edge) adjacent=true;
        if (!adjacent || walls[edge]) return false;
        cells[from]=0; cells[to]=turn; walls[edge]=true; wallOwners[edge]=turn; step++;
        turn = 3-turn;
        int[] regions=regionMasks();
        boolean red=canPlay(1,regions), blue=canPlay(2,regions);
        if (!red && !blue) finish();
        else if (turn==1 ? !red : !blue) turn=3-turn;
        return true;
    }
    private int[] regionMasks() {
        int[] masks=new int[49]; boolean[] seen=new boolean[49];
        for(int i=0;i<49;i++) if(!seen[i]) {
            ArrayDeque<Integer> queue=new ArrayDeque<>(); List<Integer> region=new ArrayList<>();
            queue.add(i);seen[i]=true;int mask=0;
            while(!queue.isEmpty()) {
                int at=queue.remove();region.add(at);mask|=cells[at];
                for(int n:neighbors(at)) if(!seen[n]&&!walls[wall(at,n)]) {seen[n]=true;queue.add(n);}
            }
            for(int at:region)masks[at]=mask;
        }
        return masks;
    }
    private boolean canPlay(int player,int[] regions) {
        for(int i=0;i<49;i++) if(cells[i]==player && regions[i]==3 && !reachable(i).isEmpty()) return true;
        return false;
    }
    void finish() {
        phase=2;java.util.Arrays.fill(score,0);java.util.Arrays.fill(largest,0);
        boolean[] seen=new boolean[49];
        for(int i=0;i<49;i++) if(!seen[i]) {
            ArrayDeque<Integer> q=new ArrayDeque<>(); q.add(i); seen[i]=true;
            int size=0, mask=0, red=0, blue=0;
            while(!q.isEmpty()) {
                int at=q.remove(); size++; if(cells[at]==1){mask|=1;red++;} if(cells[at]==2){mask|=2;blue++;}
                for(int n:neighbors(at)) if(!seen[n]&&!walls[wall(at,n)]) {seen[n]=true;q.add(n);}
            }
            if(mask==1||mask==2){int p=mask==1?1:2;score[p]+=size;largest[p]=Math.max(largest[p],size);}
            else if(mask==3){score[1]+=red;score[2]+=blue;if(red>0)largest[1]=Math.max(largest[1],1);if(blue>0)largest[2]=Math.max(largest[2],1);}
        }
        winner=score[1]==score[2] ? Integer.compare(largest[1],largest[2]) : Integer.compare(score[1],score[2]);
        if(winner<0) winner=2;
    }
    String fingerprint() {
        int h=java.util.Arrays.hashCode(cells);
        h=31*h+java.util.Arrays.hashCode(walls);h=31*h+java.util.Arrays.hashCode(wallOwners);
        h=31*h+step;h=31*h+phase;h=31*h+turn;h=31*h+winner;
        h=31*h+java.util.Arrays.hashCode(score);h=31*h+java.util.Arrays.hashCode(largest);
        return Integer.toHexString(h);
    }
    JSONObject json() throws Exception {
        JSONObject o=new JSONObject(); o.put("step",step);o.put("phase",phase);o.put("turn",turn);o.put("winner",winner);
        o.put("cells",new JSONArray(cells));o.put("walls",new JSONArray(walls));o.put("wallOwners",new JSONArray(wallOwners));o.put("score",new JSONArray(score));o.put("largest",new JSONArray(largest));return o;
    }
    static Game from(JSONObject o) throws Exception {
        Game g=new Game();g.step=o.getInt("step");g.phase=o.getInt("phase");g.turn=o.getInt("turn");g.winner=o.getInt("winner");
        JSONArray c=o.getJSONArray("cells"),w=o.getJSONArray("walls"),s=o.getJSONArray("score"),l=o.getJSONArray("largest");
        if(c.length()!=49||w.length()!=84) throw new IllegalArgumentException();
        for(int i=0;i<49;i++)g.cells[i]=c.getInt(i);
        JSONArray owners=o.optJSONArray("wallOwners");
        for(int i=0;i<84;i++){g.walls[i]=w.getBoolean(i);g.wallOwners[i]=owners!=null&&owners.length()==84?owners.getInt(i):0;}
        for(int i=0;i<3;i++){g.score[i]=s.getInt(i);g.largest[i]=l.getInt(i);}return g;
    }
}
