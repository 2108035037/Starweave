package dev.starlit.weave;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

import static dev.starlit.weave.Glyphs.*;

/** A two-leaf journal. Only the server can add an entry or consume an ingredient. */
final class BookScreen extends Screen {
    private static final int W = 312, H = 222;
    private static final int INK = 0xFF342742, PLUM = 0xFF653D6B, DARK = 0xFF231D38,
        PAPER = 0xFFF8EBD0, GILT = 0xFFE8B87C, RULE = 0xFFC6996B, MUTED = 0xFF795951,
        GOOD = 0xFF196053, BAD = 0xFFA43342, WHITE = 0xFFFFF3D8;
    private static final int[] TONES = {0xFF79596F,0xFF406477,0xFFA74446,0xFF674787,0xFF236B63};
    private record Hit(int x, int y, int w, int h, Runnable press) {
        boolean contains(double px, double py) { return px>=x && px<x+w && py>=y && py<y+h; }
    }

    private final List<Hit> hits = new ArrayList<>();
    private int tab, spread, clue, detail = -1, pending = -1, waitTicks;
    private String runes = "", note = "";
    private int noteColor = PLUM;
    private int mx, my;
    private State.View view;

    BookScreen() {
        super(Component.literal("星脉 · 符文书"));
        view = State.snapshot();
        for (int i=0; i<Spells.ALL.length; i++) {
            if (!view.known().contains(i)) { clue=i; break; }
        }
    }

    @Override public boolean isPauseScreen() { return false; }

    private int scale() { return Math.max(1, Math.min(width / (W+6), height / (H+6))); }
    private int left() { return (width - W*scale()) / 2; }
    private int top() { return (height - H*scale()) / 2; }

    @Override public void tick() {
        if (minecraft.player == null || !minecraft.player.isAlive()) { onClose(); return; }
        view = State.snapshot();
        if (pending >= 0) {
            int index=view.known().indexOf(pending);
            if (index >= 0) {
                spread=index/4;
                tab=0;
                detail=pending;
                pending=-1;
                runes="";
                note="";
            } else if (--waitTicks <= 0) {
                pending=-1;
                feedback("检查背包和等级后重试",BAD);
            }
        }
    }

    private void feedback(String message, int color) {
        note=message;
        noteColor=color;
    }

    private void selectTab(int next) {
        tab=next;
        detail=-1;
        note="";
    }

    private void turn(int step) {
        if (tab==0) {
            detail=-1;
            spread=Math.max(0,Math.min(spread+step,Math.max(0,view.known().size()-1)/4));
        } else if (tab==1 && pending < 0) {
            clue=Math.floorMod(clue+step,Spells.ALL.length);
            runes="";
            note="";
        }
    }

    private void enter(int digit) {
        if (pending>=0 || runes.length()>=5) return;
        if (runes.indexOf('0'+digit) >= 0) { feedback("同一个符文只能用一次",BAD); return; }
        runes+=digit;
        note="";
        // A valid permutation may belong to a different clue. Show its true cost
        // before the user commits, without auto-spending the other ingredient.
        if (runes.length()==5) {
            int code=Integer.parseInt(runes);
            for (var s:Spells.ALL) {
                if (s.id()==clue || s.code()!=code) continue;
                if (view.known().contains(s.id())) feedback(s.name()+"已收录",PLUM);
                else feedback(s.name()+(minecraft.player.isCreative()?" · 免材料":" · 消耗"+s.material()),PLUM);
            }
        }
    }

    private void remove(boolean all) {
        if (pending>=0) return;
        if (!runes.isEmpty()) runes=all ? "" : runes.substring(0,runes.length()-1);
        note="";
    }

    private void submit() {
        if (pending>=0 || minecraft.player==null) return;
        if (!view.hasBook()) { feedback("请先带上符文书",BAD); return; }
        if (runes.length()!=5) { feedback("还差 "+(5-runes.length())+" 个符文",MUTED); return; }
        int code=Integer.parseInt(runes);
        int match=-1;
        for (int i=0;i<Spells.ALL.length;i++) if (Spells.ALL[i].code()==code) { match=i; break; }
        if (match<0) {
            int n=0;
            String correct=Integer.toString(Spells.ALL[clue].code());
            for (int i=0;i<5;i++) if (runes.charAt(i)==correct.charAt(i)) n++;
            feedback("有 "+n+" 个位置正确，未消耗",BAD);
            return;
        }
        clue=match;
        var s=Spells.ALL[match];
        if (view.known().contains(match)) { feedback("已收录，可切换线索",GOOD); return; }
        if (!minecraft.player.isCreative()) {
            if (minecraft.player.experienceLevel<s.xp()) { feedback("顺序正确，等级不足",BAD); return; }
            if (!Spells.hasMaterial(minecraft.player,clue)) { feedback("顺序正确，还缺材料",BAD); return; }
        }
        pending=clue;
        waitTicks=60;
        feedback("墨迹正在浮现…",PLUM);
        Actions.send("learn",s.code());
    }

    @Override public boolean mouseClicked(double px, double py, int button) {
        if (button==1 && tab==1) { remove(false); return true; }
        if (button!=0) return super.mouseClicked(px,py,button);
        for (Hit hit:hits) {
            if (hit.contains((px-left())/scale(),(py-top())/scale())) {
                hit.press.run();
                hits.clear();
                return true;
            }
        }
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (dy!=0) turn(dy<0?1:-1);
        return true;
    }

    @Override public boolean keyPressed(int key,int scan,int mods) {
        if (ClientUI.BOOK.matches(key,scan)) { onClose(); return true; }
        if (key==GLFW.GLFW_KEY_LEFT || key==GLFW.GLFW_KEY_PAGE_UP) { turn(-1); return true; }
        if (key==GLFW.GLFW_KEY_RIGHT || key==GLFW.GLFW_KEY_PAGE_DOWN) { turn(1); return true; }
        if (tab==1) {
            if (key>=GLFW.GLFW_KEY_1 && key<=GLFW.GLFW_KEY_5) { enter(key-GLFW.GLFW_KEY_0); return true; }
            if (key>=GLFW.GLFW_KEY_KP_1 && key<=GLFW.GLFW_KEY_KP_5) { enter(key-GLFW.GLFW_KEY_KP_0); return true; }
            if (key==GLFW.GLFW_KEY_BACKSPACE || key==GLFW.GLFW_KEY_DELETE) { remove(key==GLFW.GLFW_KEY_DELETE); return true; }
            if (key==GLFW.GLFW_KEY_ENTER || key==GLFW.GLFW_KEY_KP_ENTER) { submit(); return true; }
        }
        return super.keyPressed(key,scan,mods);
    }

    private void text(GuiGraphics g,String t,int x,int y,int c) {
        g.drawString(font,t,x,y,c,false);
    }

    private void mid(GuiGraphics g,String t,int x,int y,int c) {
        text(g,t,x-font.width(t)/2,y,c);
    }

    private void para(GuiGraphics g,String t,int x,int y,int width,int c) {
        for (var segment:font.split(Component.literal(t),width)) {
            g.drawString(font,segment,x,y,c,false);
            y+=12;
        }
    }

    private boolean hit(int x, int y, int w, int h, Runnable press) {
        if (press==null) return false;
        Hit hit=new Hit(x,y,w,h,press);
        hits.add(hit);
        return hit.contains(mx,my);
    }

    private void button(GuiGraphics g, int x, int y, int w, String label, Runnable press) {
        boolean hover=hit(x,y,w,17,press);
        panel(g,x,y,w,17,hover?GILT:press!=null?PLUM:0xFFD8C3A8);
        mid(g,label,x+w/2,y+5,hover?DARK:press!=null?WHITE:MUTED);
    }

    private void heading(GuiGraphics g,int x,String title) {
        mid(g,title,x,37,PLUM);
        line(g,x-61,51,x-6,51,RULE);
        line(g,x+6,51,x+61,51,RULE);
        star(g,x,51,2,RULE);
    }

    private void cover(GuiGraphics g) {
        panel(g,2,23,W-4,182,0x940C0914);
        panel(g,0,20,W,182,DARK);
        panel(g,2,22,W-4,178,0xFF5D365A);
        panel(g,4,23,W-8,174,GILT);
        panel(g,5,24,W-10,172,MUTED);
        for (int i=0;i<2;i++) {
            int x=7+150*i;
            panel(g,x,28,148,167,0xFFD0AD82);
            panel(g,x,26,148,167,0xFFE3C89D);
            panel(g,x,24,148,167,PAPER);
            g.fillGradient(x+1,26,x+147,190,0x40F9F6D5,0x30DCA872);
            for(int sign:new int[]{-1,1}) {
                int edge=x+74+sign*69;
                line(g,edge,31,edge-sign*9,31,RULE);
                line(g,edge,31,edge,40,RULE);
                line(g,edge,184,edge-sign*9,184,RULE);
                line(g,edge,184,edge,175,RULE);
            }
        }
        for(int i=0;i<7;i++) {
            int shade=((7-i)*9<<24)|0x632B18;
            g.fill(154-i,25,155-i,190,shade);
            g.fill(157+i,25,158+i,190,shade);
        }
        g.fill(155,24,157,192,0xFF925D57);
        for(int i=0;i<4;i++) {
            int y=45+41*i;
            g.fill(152,y,160,y+2,MUTED);
            g.fill(153,y,159,y+1,GILT);
        }
        for(int i=0;i<3;i++) {
            int pos=i;
            int x=12+62*i;
            boolean hover=hit(x,3,58,18,()->selectTab(pos));
            panel(g,x,3,58,18,i==tab?GILT:hover?PLUM:DARK);
            mid(g,new String[]{"咒语","拼写","星途"}[i],x+29,8,i==tab?INK:WHITE);
        }
        mid(g,view.stage()>=1 ? "星图符文书" : "星 脉",235,8,GILT);
        boolean close=hit(283,3,18,17,this::onClose);
        panel(g,283,3,18,17,close?PLUM:DARK);
        line(g,289,9,295,15,WHITE);
        line(g,289,15,295,9,WHITE);
    }

    @Override @SuppressWarnings("deprecation")
    public void render(GuiGraphics g, int mouseX, int mouseY, float frame) {
        g.fillGradient(0,0,width,height,0xA20C081A,0xCA170F26);
        hits.clear();
        mx=Math.floorDiv(mouseX-left(),scale());
        my=Math.floorDiv(mouseY-top(),scale());
        g.pose().pushPose();
        g.pose().translate(left(),top(),0);
        g.pose().scale(scale(),scale(),1);
        g.drawManaged(()-> {
            cover(g);
            if (tab==1) compose(g);
            else if (tab==2) journey(g);
            else if (detail>=0) details(g);
            else journal(g);
        });
        String foot=tab==1 ? "数字 1–5 输入    退格撤销    回车铭刻" : "滚轮翻页    Esc 合书    阅读时游戏继续";
        mid(g,foot,W/2,210,0xFFEDE1F8);
        g.pose().popPose();
    }

    private void journal(GuiGraphics g) {
        heading(g,81,"第 "+(2*spread+1)+" 页");
        heading(g,231,"第 "+(2*spread+2)+" 页");
        int size=view.known().size();
        if (size==0) {
            diamond(g,81,94,25,RULE);
            diamond(g,81,94,19,PLUM);
            star(g,81,94,9,PLUM);
            star(g,54,78,2,RULE);
            star(g,113,101,3,RULE);
            mid(g,"纸上还没有墨迹",81,132,INK);
            mid(g,"第一条咒语会写在这里",81,150,MUTED);
            mid(g,"试试第一条线索",231,73,PLUM);
            para(g,"备好所需材料，把五枚符文各用一次。问号处的顺序由你来猜。",174,92,115,INK);
            button(g,182,145,98,"开始拼写",()->selectTab(1));
            return;
        }
        for(int i=0;i<4;i++) {
            int n=spread*4+i;
            int x=i<2?18:168, y=58+54*(i%2);
            if (n>=size) {
                line(g,x+11,y+23,x+47,y+23,RULE);
                diamond(g,x+63,y+23,3,RULE);
                line(g,x+79,y+23,x+115,y+23,RULE);
                continue;
            }
            int id=view.known().get(n);
            var s=Spells.ALL[id];
            boolean hot=hit(x,y,126,47,()->detail=id);
            panel(g,x,y,126,47,hot?0xFFDCBEA8:0xFFF0DCBB);
            disc(g,x+21,y+23,15,DARK);
            circle(g,x+21,y+23,13,PLUM);
            spell(g,id,x+21,y+23,hot?WHITE:GILT);
            text(g,s.name(),x+43,y+11,INK);
            text(g,s.cost()+" 魔能",x+43,y+27,MUTED);
            if (hot) star(g,x+116,y+23,2,PLUM);
        }
        button(g,21,167,55,"< 上页",spread>0 ? ()->turn(-1) : null);
        button(g,236,167,55,"下页 >",size>(spread+1)*4 ? ()->turn(1) : null);
        mid(g,size+" / "+Spells.ALL.length,111,172,MUTED);
        mid(g,"点图标",202,172,MUTED);
    }

    private void details(GuiGraphics g) {
        var s=Spells.ALL[detail];
        heading(g,81,s.name());
        heading(g,231,"术式");
        disc(g,81,84,23,DARK);
        circle(g,81,84,20,GILT);
        spell(g,detail,81,84,GILT);
        mid(g,s.cost()+" 魔能   "+ClientUI.seconds(s.cooldown())+" 冷却",81,116,PLUM);
        String combination=Integer.toString(s.code());
        for(int i=0;i<5;i++) {
            int digit=combination.charAt(i)-'0';
            int x=33+i*24;
            rune(g,digit,x,139,TONES[digit-1]);
            mid(g,""+digit,x,150,MUTED);
        }
        button(g,36,167,90,"< 返回书页",()->detail=-1);
        para(g,s.description(),172,64,117,INK);
        mid(g,"按住 "+ClientUI.binding(ClientUI.CAST)+" 打开轮盘",231,143,PLUM);
        mid(g,"指向图标后松开",231,157,MUTED);
        if (view.stage()==1) button(g,183,170,96,"星途有新发现",()->selectTab(2));
    }

    private void compose(GuiGraphics g) {
        var s=Spells.ALL[clue];
        boolean known=view.known().contains(clue);
        boolean creative=minecraft.player.isCreative();
        boolean level=creative || minecraft.player.experienceLevel>=s.xp();
        boolean material=creative || Spells.hasMaterial(minecraft.player,clue);
        heading(g,81,"线索 "+(clue+1)+" / "+Spells.ALL.length);
        heading(g,231,"五符铭刻");
        mid(g,s.name(),81,61,INK);
        panel(g,24,76,114,20,0xFFEDDCB9);
        mid(g,known ? Integer.toString(s.code()) : s.clue(),81,82,PLUM);
        text(g,"经验等级 "+s.xp(),23,104,level?GOOD:BAD);
        text(g,creative?"创造":level?"已达到":"未达到",107,104,level?GOOD:BAD);
        text(g,"材料  "+s.material()+" ×1",23,119,material?GOOD:BAD);
        text(g,creative?"创造模式免材料":material?"已备齐":"背包中缺少材料",23,132,material?GOOD:BAD);
        mid(g,known?"已收录": "问号处试填余下符文",81,149,MUTED);
        button(g,21,167,57,"< 上条",()->turn(-1));
        button(g,84,167,57,"下条 >",()->turn(1));

        for(int i=0;i<5;i++) {
            int digit=i+1, x=183+i*24;
            boolean filled=i<runes.length();
            boolean used=runes.indexOf('0'+digit)>=0;
            boolean hot=hit(x-11,89,22,39,used ? null : ()->enter(digit));
            panel(g,x-10,61,20,21,filled?DARK:0xFFE5CFAB);
            if (filled) rune(g,runes.charAt(i)-'0',x,71,GILT);
            else if (i==runes.length()) line(g,x-5,77,x+5,77,PLUM);
            else star(g,x,71,1,RULE);
            panel(g,x-10,89,20,20,hot?GILT:used?0xFFDCCBAE:TONES[i]);
            rune(g,digit,x,99,hot?INK:used?MUTED:WHITE);
            mid(g,digit+Spells.runeName(digit),x,114,used?MUTED:INK);
        }
        mid(g,note.isEmpty()?"点符文，每枚只能用一次":note,231,130,note.isEmpty()?MUTED:noteColor);
        button(g,171,145,57,"撤销",runes.isEmpty()?null:()->remove(false));
        button(g,234,145,57,"清空",runes.isEmpty()?null:()->remove(true));
        if (known && runes.isEmpty()) button(g,171,167,120,"查看咒语",()->{ selectTab(0); detail=clue; spread=view.known().indexOf(clue)/4; });
        else if (!view.hasBook()) button(g,171,167,120,"请先带上符文书",null);
        else button(g,171,167,120,"铭刻  "+runes.length()+" / 5",pending<0 ? this::submit : null);
    }

    private void journey(GuiGraphics g) {
        int stage=view.stage();
        heading(g,81,"修行");
        heading(g,231,stage==0?"未名星图":stage==1?"奶奶的邀请":stage==2?"星上静修":"星辉觉醒");
        mid(g,"魔力 "+view.label(),81,62,PLUM);
        panel(g,24,77,114,7,DARK);
        int amount=Math.max(0,Math.min(110,Math.round(view.progress()*110)));
        if(amount>0) g.fill(26,79,26+amount,82,0xFF000000 | State.color(view.level()));
        String mana=view.pool();
        mid(g,(font.width(mana)>104?"":"魔能 ")+mana,81,92,PLUM);
        para(g,"击败怪物积累魔力。进食、睡眠和靠近生灵能补充魔能。",23,111,118,INK);
        para(g,"在紫水晶块上潜行，四方放青金石块可强化。",23,153,118,MUTED);

        if(stage==0) {
            // Light a new point along the constellation for each discovery.
            int[] points={181,89,191,76,204,81,218,65,232,72,240,88,255,91,266,75,284,82,276,99};
            for(int i=1;i<10;i++) line(g,points[2*i-2],points[2*i-1],points[2*i],points[2*i+1],RULE);
            for(int i=0;i<10;i++) {
                int x=points[2*i],y=points[2*i+1];
                if(i<view.known().size()) star(g,x,y,3,PLUM);
                else diamond(g,x,y,2,MUTED);
            }
            mid(g,"已点亮 "+view.known().size()+" / 10",231,112,PLUM);
            para(g,"每学会一道咒语，就有一颗星亮起来。",173,130,117,INK);
            button(g,181,167,100,"寻找线索",()->selectTab(1));
            return;
        }
        String next=switch(stage) {
            case 1 -> "十颗星已点亮。现在就能跟随奶奶前往灵潮星。也可以合上书，日后再去。";
            case 2 -> "靠近打坐的奶奶，按住潜行键静修 10 秒。";
            default -> "按住"+ClientUI.binding(ClientUI.FORMS)+"选择化身。手持紫水晶碎片，潜行右击动物记录外形。";
        };
        para(g,next,172,65,119,INK);
        if(stage>=3) para(g,"星辉体双击跳跃起飞，在灵潮星飞到 Y=244 即可返回。",172,119,119,MUTED);
        else para(g,"在主世界与灵潮星之间可随时往返。",172,125,119,MUTED);
        button(g,174,167,114,view.onStar()?"返回主世界":stage==1?"跟随奶奶":"前往灵潮星",()->{
            onClose();
            Actions.send("travel",0);
        });
    }
}
