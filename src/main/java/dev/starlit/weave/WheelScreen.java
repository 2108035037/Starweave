package dev.starlit.weave;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** A hold-and-release radial menu. The blind spot in the middle always cancels. */
final class WheelScreen extends Screen {
    private static final List<Integer> FORMS = List.of(0,1,2,3,4,5,6,7);
    private final boolean forms;
    private final List<Integer> slots;
    private final KeyMapping binding;
    private int selected = -1;

    WheelScreen(boolean forms, List<Integer> known) {
        super(Component.literal(forms ? "化身轮盘" : "咒语轮盘"));
        this.forms = forms;
        this.slots = forms ? FORMS : List.copyOf(known);
        this.binding = forms ? ClientUI.FORMS : ClientUI.CAST;
    }

    @Override public boolean isPauseScreen() { return false; }

    private void finish() {
        if (minecraft.screen != this) return;
        boolean valid = minecraft.isWindowActive() && minecraft.player != null && minecraft.player.isAlive();
        onClose();
        if (valid && selected >= 0) {
            int id=slots.get(selected);
            if (forms && id==7 && State.snapshot().animal().isEmpty()) {
                minecraft.player.displayClientMessage(Component.literal("主手持紫水晶碎片，潜行右击动物记录外形"),true);
            } else Actions.send(forms ? "form" : "cast", id);
        }
    }

    @Override public boolean keyReleased(int key, int scan, int mods) {
        if (binding.matches(key,scan)) {
            finish();
            return true;
        }
        return super.keyReleased(key,scan,mods);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (binding.matchesMouse(button)) {
            finish();
            return true;
        }
        return super.mouseReleased(x,y,button);
    }

    @Override public void tick() {
        if (!minecraft.isWindowActive() || minecraft.player == null || !minecraft.player.isAlive()) {
            onClose();
            return;
        }
        // setScreen clears logical KeyMapping state. Consult the actual button as
        // fallback for very fast taps whose release event preceded screen creation.
        var key = binding.getKey();
        long window = minecraft.getWindow().getWindow();
        if (key.getType() == InputConstants.Type.KEYSYM && !binding.isUnbound()
            && GLFW.glfwGetKey(window,key.getValue()) == GLFW.GLFW_RELEASE) finish();
        else if (key.getType() == InputConstants.Type.MOUSE
            && GLFW.glfwGetMouseButton(window,key.getValue()) == GLFW.GLFW_RELEASE) finish();
    }

    private static boolean ready(State.View s, int id) {
        return id==7 ? !s.animal().isEmpty() : id < 2 || (s.vessels() & (1 << id)) != 0;
    }

    private void text(GuiGraphics g, String words, int y, int color) {
        g.drawString(font,words,(width-font.width(words))/2,y,color,false);
    }

    @Override @SuppressWarnings("deprecation")
    public void render(GuiGraphics g, int mouseX, int mouseY, float frame) {
        State.View v = State.snapshot();
        int x = width/2, y = height/2;
        int radius = Math.max(65,Math.min(88, Math.min(x-26,y-46)));
        int accent = forms ? 0xFFFF9BDA : 0xFF000000 | State.color(v.level());
        selected = WheelMath.slot(mouseX - x,mouseY - y,slots.size());
        g.fillGradient(0,0,width,height,0x8F0A071C,0xB6190F26);
        g.drawManaged(() -> {
            Glyphs.disc(g,x,y,radius+12,0xAB151128);
            Glyphs.circle(g,x,y,radius-7,0x776F6096);
            Glyphs.circle(g,x,y,radius+12,0xBD957EA5);
            Glyphs.disc(g,x,y,radius-24,0xCF1A152B);
            for (int i=0; i<slots.size(); i++) {
                int id = slots.get(i);
                double a = i * 2 * Math.PI / slots.size();
                int cx = x + (int)Math.round(radius * Math.sin(a));
                int cy = y - (int)Math.round(radius * Math.cos(a));
                boolean hot = selected == i;
                boolean ok = forms ? ready(v,id) : v.mana() >= Spells.ALL[id].cost() && v.cooldown() <= 0;
                if (hot) {
                    int sx = x + (int)Math.round((radius-23) * Math.sin(a));
                    int sy = y - (int)Math.round((radius-23) * Math.cos(a));
                    Glyphs.line(g,sx,sy,cx,cy,accent);
                    Glyphs.star(g,sx,sy,2,accent);
                }
                int tone = ok ? 0xFFE8DDFF : (forms ? 0xFFFFD49D : 0xFF978EA9);
                Glyphs.disc(g,cx,cy,hot?16:14,hot ? accent : forms && v.form()==id ? 0xFFFFDA9B : 0xFF655880);
                Glyphs.disc(g,cx,cy,13,hot?0xFF413052:0xFF211A34);
                if (forms) Glyphs.vessel(g,id,cx,cy,hot ? accent : tone);
                else Glyphs.spell(g,id,cx,cy,hot ? accent : tone);
            }
            Glyphs.star(g,x,y-24,3,accent);
        });
        text(g,forms ? "化  身" : "施  法",y-radius-36,0xFFFFD99C);
        if (selected < 0) {
            text(g,"滑向图标",y-8,0xFFF6EBFF);
            text(g,"回中取消",y+7,0xFFBAAECD);
            text(g,"松开 " + ClientUI.binding(binding) + " 确认    Esc 取消",y+radius+27,0xFFF5E8FF);
        } else {
            int id=slots.get(selected);
            if (forms) {
                boolean made=ready(v,id);
                String label=Forms.name(id);
                int maxLabel=2*(radius-30);
                if (font.width(label)>maxLabel) label=font.plainSubstrByWidth(label,maxLabel-9)+"…";
                text(g,label,y-10,0xFFFFE8FA);
                text(g,made ? (v.form()==id ? "当前形态" : "自由切换") : id==7 ? "未记录" : "新容器",y+6,made?accent:0xFFFFD59D);
                String note = made ? Forms.ability(id) : minecraft.player.isCreative()
                    ? "松开制作并切换，创造模式免材料" : "松开制作并切换，消耗 " + Forms.material(id);
                if(id==7) note="主手持紫水晶碎片，潜行右击动物"+(made?"可替换外形":"记录外形");
                text(g,note,y+radius+27,0xFFFFEADA);
            } else {
                var spell = Spells.ALL[id];
                text(g,spell.name(),y-10,0xFFF3ECFF);
                boolean ok = v.mana() >= spell.cost() && v.cooldown() <= 0;
                String cost = v.cooldown() > 0 ? "冷却 " + ClientUI.seconds(v.cooldown())
                    : ok ? spell.cost() + " 魔能" : "魔能不足";
                text(g,cost,y+6,ok?accent:0xFFFF9DA8);
                text(g,"松开施法    回中或 Esc 取消",y+radius+27,0xFFF5E8FF);
            }
        }
    }
}
