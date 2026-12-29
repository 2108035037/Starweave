package dev.starlit.weave;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Only initialized on the physical client. The integrated server owns player state. */
public final class ClientUI {
    static final KeyMapping BOOK = key("book", GLFW.GLFW_KEY_B);
    static final KeyMapping CAST = key("cast", GLFW.GLFW_KEY_R);
    static final KeyMapping FORMS = key("forms", GLFW.GLFW_KEY_V);

    static final KeyMapping LOCKS = key("locks", GLFW.GLFW_KEY_H);
    static final KeyMapping GRAB = key("grab", GLFW.GLFW_KEY_G);
    static final KeyMapping THROW = key("throw", GLFW.GLFW_KEY_X);
    static final KeyMapping BLOCK = key("block", GLFW.GLFW_KEY_C);
    static final KeyMapping RELEASE = key("release", GLFW.GLFW_KEY_Z);

    private ClientUI() {}

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.starweave." + name, InputConstants.Type.KEYSYM, code, "key.categories.starweave");
    }

    public static void init(IEventBus bus) {
        bus.addListener(ClientUI::register);
        NeoForge.EVENT_BUS.addListener(ClientUI::tick);
        NeoForge.EVENT_BUS.addListener(ClientUI::hud);
    }

    private static void register(RegisterKeyMappingsEvent e) {
        e.register(BOOK);
        e.register(CAST);
        e.register(FORMS);
        for (KeyMapping k : new KeyMapping[]{LOCKS,GRAB,THROW,BLOCK,RELEASE}) e.register(k);
    }

    public static void openBook() {
        Minecraft client = Minecraft.getInstance();
        if (client.getSingleplayerServer() != null && client.screen == null && client.player != null)
            client.setScreen(new BookScreen());
    }

    private static void message(String text) {
        Minecraft.getInstance().player.displayClientMessage(Component.literal(text), true);
    }

    static String binding(KeyMapping key) {
        return key.getTranslatedKeyMessage().getString();
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean book = BOOK.consumeClick(), cast = CAST.consumeClick(), forms = FORMS.consumeClick();
        boolean locks = LOCKS.consumeClick(), grab = GRAB.consumeClick(), launch = THROW.consumeClick(),
                block = BLOCK.consumeClick(), release = RELEASE.consumeClick();
        if (!(book || cast || forms || locks || grab || launch || block || release) || mc.getSingleplayerServer() == null || mc.player == null
            || mc.screen != null || !mc.player.isAlive() || mc.player.isSpectator()) return;
        State.View v = State.snapshot();
        if (book) {
            if (v.hasBook() || v.stage() >= 3 || v.onStar()) openBook();
            else message("把符文书放在背包里，再打开它。");
        } else if (cast) {
            if (v.known().isEmpty()) message("先在符文书的「拼写」页试出一条咒语。");
            else if (!v.hasBook() && v.stage() < 3) message("施法时，符文书需要留在背包里。");
            else mc.setScreen(new WheelScreen(false, v.known()));
        } else if (forms) {
            if (v.stage() < 3 && mc.player.isCreative()) Actions.send("form", v.form() == 1 ? 0 : 1);
            else if (v.stage() < 3) message("「星途」中还有未完成的试炼。");
            else mc.setScreen(new WheelScreen(true, v.known()));
        } else if (v.form() == 1) {
            if (release) Actions.send("release",0);
            else if (locks) Actions.send("locks",net.minecraft.client.gui.screens.Screen.hasShiftDown() ? HairControl.count()%7+1 : 0);
            else if (launch) Actions.send("throw",0);
            else if (block) Actions.send("block",0);
            else if (grab) Actions.send("grab",0);
        }
    }

    @SuppressWarnings("deprecation")
    private static void hud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSingleplayerServer() == null || mc.player == null || mc.options.hideGui
            || mc.screen != null || mc.player.isSpectator() || mc.getDebugOverlay().showDebugScreen()) return;
        State.View v = State.snapshot();
        if (v.form() != 1 && !v.hasBook() && v.known().isEmpty() && v.progress() <= 0 && v.level() <= 1) return;
        GuiGraphics g = event.getGuiGraphics();
        int accent = 0xFF000000 | State.color(v.level());
        String magic = "魔力 " + v.label();
        String energy = v.pool();
        int w = Math.max(108, mc.font.width(magic) + mc.font.width(energy) + 22);
        int right = 10 + w;
        int amount = Math.min(w, (int)Math.ceil(w * v.ratio()));
        int progress = Math.min(w, Math.round(w * v.progress()));
        g.drawManaged(() -> {
            Glyphs.panel(g, 5, 5, w + 10, 28, 0xBD141329);
            Glyphs.star(g,14,13,3,accent);
            g.fill(10,20,right,25,0xE23C3451);
            if (amount > 0) {
                g.fill(10,20,10+amount,25,accent);
                g.fill(10,20,10+amount,21,0x91FFFFFF);
            }
            for (int i = 1; i <= 4; i++) {
                int x = 10 + w*i/5;
                g.fill(x,20,x+1,25,0x73141329);
            }
            g.fill(10,27,right,29,0xFF544563);
            if (progress > 0) g.fill(10,27,10+progress,29,0xFFFFD892);
        });
        g.drawString(mc.font,magic,21,9,0xFFF8F0FE,false);
        g.drawString(mc.font,energy,right-mc.font.width(energy),9,0xFFE2DAFA,false);
        if (v.form() == 1) {
            int used = HairControl.targets().size(), total = HairControl.count();
            int y = v.cooldown()>0 ? 49 : 35;
            String status = HairControl.preview() != null ? binding(BLOCK)+" 放下" : "灵发 "+used+"/"+total;
            Glyphs.panel(g,5,y,w+10,15,0xC41D102D);
            for(int i=0;i<7;i++)
                Glyphs.star(g,13+i*9,y+7,3,i<used ? 0xFFFFF4AE : i<total ? 0xFFFF68C5 : 0xFF534256);
            g.drawString(mc.font,status,right-mc.font.width(status),y+3,0xFFFFD7F2,false);
        }
        if (v.cooldown() > 0) {
            g.drawString(mc.font, "冷却 " + seconds(v.cooldown()), 9, 36, 0xFFFFEAC4);
        }
    }

    static String seconds(int ticks) {
        int tenths = ticks / 2 + ticks % 2;
        return tenths % 10 == 0 ? tenths/10 + "s" : tenths/10 + "." + tenths%10 + "s";
    }
}
