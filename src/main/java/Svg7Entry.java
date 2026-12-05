import com.litemod.MacroBridge;

import dev.xavier.stein.loader.api.SteinMod;
import dev.xavier.stein.loader.api.event.*;

/** Registers the legacy macro engine with the Loader 0.2 event API. */
public final class Svg7Entry implements SteinMod {
    public Svg7Entry() {
        MacroBridge macro = new MacroBridge();
        Events.on(GameStarted.class, event -> macro.afterStartGame());
        Events.on(ClientTick.End.class, event -> macro.onTickEnd());
        Events.on(KeyInput.Post.class, event -> macro.onKeyInput());
        Events.on(MouseInput.Post.class, event -> macro.onMouseInput());
        Events.on(HudDraw.UnderGrid.class, event -> macro.onOverlay(event.partialTicks()));
        Events.on(ScreenDraw.Pre.class, event ->
            macro.beforeDrawScreen(event.screen(), event.mouseX(), event.mouseY(), event.partialTicks()));
        Events.on(ScreenDraw.Post.class, event ->
            macro.afterDrawScreen(event.screen(), event.mouseX(), event.mouseY(), event.partialTicks()));
        Events.on(ScreenMouse.Pre.class, event -> {
            if (macro.onGuiMouseInput(event.screen())) event.cancel();
        });
        Events.on(ChatReceived.class, event -> {
            eu message = (eu) macro.onChat(event.message());
            if (message == null) event.cancel();
            else event.message(message);
        });
        Events.on(ServerJoined.class, event -> macro.onJoinGame());
    }
}
