package dev.starlit.weave;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Local integrated server only. No commands, permissions or LAN connection needed. */
final class Actions {
    static void send(String action,int value){
        var mc=Minecraft.getInstance();
        var server=mc.getSingleplayerServer();
        if(mc.player==null)return;
        if(server==null){
            mc.player.displayClientMessage(Component.literal("星脉仅支持本地单人世界"),true);
            return;
        }
        var id=mc.player.getUUID();
        server.execute(() -> {
            var p=server.getPlayerList().getPlayer(id);
            if(p==null || !p.isAlive() || p.isSpectator() || !server.isSingleplayerOwner(p.getGameProfile()))return;
            handle(p,action,value);
            State.publish(p);
        });
    }
    static void handle(ServerPlayer p,String action,int value){
        switch(action){
            case "learn" -> { if(State.hasBook(p)) Spells.learn(p,value); }
            case "cast" -> { if(State.hasBook(p)||State.stage(p)>=3) Spells.cast(p,value); }
            case "travel" -> { if(State.stage(p)>=1 && (State.hasBook(p)||State.stage(p)>=3||StarWorld.isStar(p))) StarWorld.travel(p); }
            case "form" -> Forms.choose(p,value);
            case "locks", "grab", "throw", "release", "block" -> HairControl.action(p,action,value);
        }
    }
    private Actions(){}
}
