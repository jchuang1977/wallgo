package com.jchuang1977.wallgo;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class RulesActivity extends Activity {
    private final int ink=0xff211b19;
    private final int muted=0xff635a53;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(0xffe9e1d6);
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);page.setPadding(dp(18),dp(18),dp(18),dp(28));scroll.addView(page);

        Button back=new Button(this);back.setText("← 返回棋盤");back.setAllCaps(false);back.setTextColor(Color.WHITE);back.setBackground(shape(0xff39322e,12));page.addView(back);back.setOnClickListener(v->finish());
        TextView eyebrow=text("雙人 Wall Go I · 新手教學",14,muted,true);page.addView(eyebrow,spaced(22));
        TextView title=text("牆壁圍棋怎麼玩？",27,ink,true);page.addView(title);
        TextView intro=text("目標很簡單：移動棋子、蓋牆，把只有自己棋子的區域圍起來。",17,ink,false);page.addView(intro,spaced(8));

        section(page,"01","先把棋子放上盤","7×7 棋盤上，紅、藍雙方各有 4 顆棋。開局時各有 2 顆已放好；其餘棋子依「紅 → 藍 → 藍 → 紅」的順序，點灰點放到空格。",0xffcc4241);
        section(page,"02","每回合先移動","點自己的棋子，再點灰點。可往上下左右走 0～2 格；走 2 格時可以轉彎。不能穿過棋子或牆。若至少能走 1 格，也可以選原格不移動。",0xff287bb5);
        section(page,"03","移動後一定要築牆","點所選目的格旁的半透明短線，蓋 1 道牆，這一回合才算完成。紅方築的牆是紅色、藍方築的是藍色；兩種牆都會擋住雙方。棋盤外圍也算牆。",0xffcc4241);
        section(page,"04","怎樣算自己的地盤？","牆把區域完全隔開後，如果區域裡只有你的棋子，整個區域的格數都算你的分數。沒有棋子的區域，或有雙方棋子的區域，通常不計分。",0xff287bb5);
        section(page,"05","何時結束、誰贏？","所有棋子都被牆隔在各自的地盤，或混合區域中的棋子都不能動時，遊戲結束並計分。只有一種顏色的區域全算該方，空區不計分。困在同一區且都不能動的棋子各算自己所在的 1 格。總格數較多者獲勝，同分比較最大地盤，仍同分便是平局。",0xffcc4241);

        LinearLayout tip=new LinearLayout(this);tip.setOrientation(LinearLayout.VERTICAL);tip.setPadding(dp(16),dp(14),dp(16),dp(14));tip.setBackground(shape(0xffe7f0ec,14));page.addView(tip,spaced(16));
        tip.addView(text("照著畫面操作",19,0xff175b44,true));
        tip.addView(text("放子：點灰點。\n對局：點自己的棋子 → 點可到達的灰點或原格 → 點半透明的牆。\n自己的棋子都已隔在獨有地盤，或混合區沒有棋子可移動時，系統會跳過你的回合。",16,ink,false),spaced(7));

        TextView note=text("目前 App 支援雙人 Wall Go I；同機、對戰 AI、網路房間都使用以上規則。",14,muted,false);page.addView(note,spaced(16));
        setContentView(scroll);
    }
    private void section(LinearLayout page,String number,String heading,String body,int accent) {
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);card.setPadding(dp(16),dp(14),dp(16),dp(16));card.setBackground(shape(0xfffaf7f1,14));page.addView(card,spaced(14));
        card.addView(text(number+"  "+heading,20,accent,true));
        card.addView(text(body,16,ink,false),spaced(8));
    }
    private TextView text(String value,int size,int color,boolean bold) {
        TextView view=new TextView(this);view.setText(value);view.setTextSize(size);view.setTextColor(color);view.setLineSpacing(dp(3),1.08f);if(bold)view.setTypeface(null,1);return view;
    }
    private LinearLayout.LayoutParams spaced(int top) {LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(top);return params;}
    private GradientDrawable shape(int color,int radius) {GradientDrawable drawable=new GradientDrawable();drawable.setColor(color);drawable.setCornerRadius(dp(radius));return drawable;}
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
}
