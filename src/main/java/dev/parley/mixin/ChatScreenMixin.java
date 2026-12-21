package dev.parley.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.parley.Parley;
import dev.parley.api.Plugins;
import dev.pane.PopupMenu;
import dev.parley.chat.ChatAccess;
import dev.parley.chat.ChatKeys;
import dev.parley.chat.DmTabs;
import dev.parley.chat.Replacements;
import dev.parley.compat.Game;
import dev.parley.ui.ChannelPalette;
import dev.parley.ui.ChatApp;
import dev.parley.ui.ChatFrame;
import dev.parley.ui.ChatPeek;
import dev.parley.ui.ChatTabBar;
import dev.parley.ui.FilterScreen;
import dev.parley.ui.LinkCard;
import dev.parley.ui.MembersPanel;
import dev.parley.ui.UserCards;
import dev.pane.Input;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//? if <1.20 {
/*import com.mojang.blaze3d.vertex.PoseStack;
*///?} else if <26 {
import net.minecraft.client.gui.GuiGraphics;
//?} else {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?}
//? if >=1.21.9 {
/*import dev.pane.compat.Events;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
*///?}

/** The DM tabs in the open chat, and what is typed in one sent to its player. */
@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin extends Screen {
    @Shadow protected EditBox input;
    @Shadow private int historyPos;
    //? if <26 {
    @Shadow net.minecraft.client.gui.components.CommandSuggestions commandSuggestions;
    //?} else {
    /*@Shadow private net.minecraft.client.gui.components.CommandSuggestions commandSuggestions;
    *///?}

    //? if <1.21 {
    @Shadow public abstract boolean handleChatInput(String typed, boolean addToHistory);
    //?} else {
    /*@Shadow public abstract void handleChatInput(String typed, boolean addToHistory);
    *///?}

    /** While sending the corrected text, which isn't corrected again. */
    private boolean parley$corrected;

    protected ChatScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void parley$opened(CallbackInfo ci) {
        DmTabs.chatOpen(true);
        ChatApp.opened(input);
    }

    /** The full-width bar under the input: none with the chat app, whose input sits in its own field. */
    //? if <1.20 {
    /*@ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/ChatScreen;fill(Lcom/mojang/blaze3d/vertex/PoseStack;IIIII)V", ordinal = 0), index = 3)
    *///?} else if <26 {
    @ModifyArg(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 0), index = 2)
    //?} else {
    /*@ModifyArg(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V", ordinal = 0), index = 2)
    *///?}
    private int parley$noInputBar(int x2) {
        return ChatApp.ownInput() ? 2 : x2;
    }

    @Inject(method = "removed", at = @At("TAIL"))
    private void parley$closed(CallbackInfo ci) {
        DmTabs.chatOpen(false);
        ChatApp.closed();
    }

    // first, so that command suggestions cover the tabs
    //? if <1.20 {
    /*@Inject(method = "render", at = @At("HEAD"))
    private void parley$renderTabs(PoseStack raw, int mx, int my, float delta, CallbackInfo ci) {
    *///?} else if <26 {
    @Inject(method = "render", at = @At("HEAD"))
    private void parley$renderTabs(GuiGraphics raw, int mx, int my, float delta, CallbackInfo ci) {
    //?} else {
    /*@Inject(method = "extractRenderState", at = @At("HEAD"))
    private void parley$renderTabs(GuiGraphicsExtractor raw, CallbackInfo ci) {
        int mx = raw.mouseX(), my = raw.mouseY();
    *///?}
        //? if <1.20 || >=1.21.6 {
        /*dev.pane.compat.GuiGraphics g = new dev.pane.compat.GuiGraphics(raw);
        *///?} else {
        GuiGraphics g = raw;
        //?}
        ChatApp.layout(width, height, input);
        ChatKeys.guard(input);
        ChatPeek.render(g, height);
        // the app's columns in its frame: the whole screen, or a window
        int fx = ChatFrame.x, fy = ChatFrame.y, fw = ChatFrame.w, fh = ChatFrame.h;
        ChatFrame.background(g);
        // the mouse on a card or under the palette: the columns below see none, nothing there lights up
        boolean covered = ChannelPalette.isOpen() || UserCards.covers(mx, my);
        int lx = covered ? -10000 : mx - fx, ly = covered ? -10000 : my - fy;
        g.pose().pushPose();
        g.pose().translate(fx, fy, 0);
        ChatApp.render(g, font, fw, fh, lx, ly);
        g.pose().popPose();
        // the lists, in the window or at the screen's sides
        ChatFrame.lists();
        int sx = covered ? -10000 : mx - ChatFrame.x, sy = covered ? -10000 : my - ChatFrame.y;
        g.pose().pushPose();
        g.pose().translate(ChatFrame.x, ChatFrame.y, 0);
        ChatTabBar.render(g, font, ChatFrame.h, sx, sy);
        MembersPanel.render(g, font, ChatFrame.w, ChatFrame.h, sx, sy);
        g.pose().popPose();
        ChatFrame.messages();
        UserCards.render(g, font, width, height, mx, my);
        UserCards.renderCompact(g, font, mx, my);
        LinkCard.render(g, font);
        PopupMenu.render(g, font, mx, my);
        ChannelPalette.render(g, font, mx, my);
    }

    //? if <1.20 {
    /*@Inject(method = "render", at = @At("TAIL"))
    private void parley$renderHint(PoseStack raw, int mx, int my, float delta, CallbackInfo ci) {
    *///?} else if <26 {
    @Inject(method = "render", at = @At("TAIL"))
    private void parley$renderHint(GuiGraphics raw, int mx, int my, float delta, CallbackInfo ci) {
    //?} else {
    /*@Inject(method = "extractRenderState", at = @At("TAIL"))
    private void parley$renderHint(GuiGraphicsExtractor raw, CallbackInfo ci) {
        int mx = raw.mouseX(), my = raw.mouseY();
    *///?}
        //? if <1.20 || >=1.21.6 {
        /*dev.pane.compat.GuiGraphics g = new dev.pane.compat.GuiGraphics(raw);
        *///?} else {
        GuiGraphics g = raw;
        //?}
        // back in the pane, wherever another mod put it while drawing
        ChatApp.layout(width, height, input);
        // not under the completion list Tab opens on an empty input
        if (((CommandSuggestionsAccess) commandSuggestions).parley$suggestions() == null) ChatTabBar.renderHint(g, font, input);
        ChatTabBar.renderCounter(g, font, input, width);
    }

    //? if <1.21.9 {
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void parley$clickTab(double mx, double my, int button, CallbackInfoReturnable<Boolean> cir) {
    //?} else {
    /*@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void parley$clickTab(MouseButtonEvent event, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
        double mx = event.x(), my = event.y();
        int button = event.button();
    *///?}
        // an open menu first: it may lie over any panel
        double lx = mx - ChatFrame.x, ly = my - ChatFrame.y;
        // the palette over everything: a click anywhere is its own
        if (ChannelPalette.click(mx, my, button) || PopupMenu.click(mx, my) || UserCards.click(mx, my, button) || ChatApp.click((ChatScreen) (Object) this, input, lx, ly, button)
                || parley$clickLists(mx, my, button)) {
            cir.setReturnValue(true);
            return;
        }
        // middle-click, or Alt+click, a line: hide lines like it. Right-click is Chat Patches' menu
        if (button == InputConstants.MOUSE_BUTTON_MIDDLE || (button == InputConstants.MOUSE_BUTTON_LEFT && Input.INSTANCE.alt())) {
            GuiMessage message = ChatAccess.get().parley$messageAt(mx, my);
            if (message != null) {
                Input.INSTANCE.open(new FilterScreen(this, message));
                cir.setReturnValue(true);
            }
        }
    }

    /** A click on the channels or the members, in the window or at the screen's sides. */
    @Unique
    private boolean parley$clickLists(double mx, double my, int button) {
        ChatFrame.lists();
        double lx = mx - ChatFrame.x, ly = my - ChatFrame.y;
        boolean used = ChatTabBar.click(font, ChatFrame.h, lx, ly, button) || MembersPanel.click(ChatFrame.w, ChatFrame.h, lx, ly, button);
        ChatFrame.messages();
        return used;
    }

    /** The wheel on the channels or the members. */
    @Unique
    private boolean parley$scrollLists(double mx, double my, double delta) {
        ChatFrame.lists();
        double lx = mx - ChatFrame.x, ly = my - ChatFrame.y;
        boolean used = ChatTabBar.scroll(ChatFrame.h, lx, ly, delta) || MembersPanel.scroll(ChatFrame.w, ChatFrame.h, lx, ly, delta);
        ChatFrame.messages();
        return used;
    }

    /** The wheel over the sidebar or the members list scrolls them, not the chat. */
    //? if <1.20.2 {
    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void parley$scrollPanels(double mx, double my, double delta, CallbackInfoReturnable<Boolean> cir) {
    //?} else {
    /*@Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void parley$scrollPanels(double mx, double my, double dx, double delta, CallbackInfoReturnable<Boolean> cir) {
    *///?}
        double lx = mx - ChatFrame.x, ly = my - ChatFrame.y;
        if (ChannelPalette.scroll(delta) || UserCards.scroll(mx, my, delta) || parley$scrollLists(mx, my, delta)
                || ChatApp.scroll(ChatFrame.w, ChatFrame.h, lx, ly, delta)) cir.setReturnValue(true);
    }

    // Ctrl+Tab and Ctrl+Shift+Tab, as browsers switch tabs; Tab alone still completes
    //? if <1.21.9 {
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void parley$cycleTabs(int key, int scan, int mods, CallbackInfoReturnable<Boolean> cir) {
    //?} else {
    /*@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void parley$cycleTabs(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        int key = event.key(), scan = Events.INSTANCE.scancode(event), mods = event.modifiers();
    *///?}
        // a character comes right after its own key press, never after another; KeyboardHandlerMixin drops it
        ChatKeys.swallowChar = false;
        // Ctrl+Space: the palette, to go to a channel or a DM by typing; while open, every key is its own
        if (key == InputConstants.KEY_SPACE && ChatKeys.ctrlOnly(mods) && ChatApp.focused()) {
            ChannelPalette.toggle();
            ChatKeys.swallowChar = true;
            cir.setReturnValue(true);
            return;
        }
        if (ChannelPalette.key(key, scan, mods)) {
            cir.setReturnValue(true);
            return;
        }
        // a card's box has the keys; Esc closes the card before the chat
        if (UserCards.key(key, scan, mods)) {
            cir.setReturnValue(true);
            return;
        }
        if (ChatApp.focused()) {
            // Ctrl+F: the keys to the search box, or back to the input
            if (key == InputConstants.KEY_F && ChatKeys.ctrlOnly(mods)) {
                ChatApp.focusSearch(!ChatApp.INSTANCE.getSearchFocused());
                ChatKeys.swallowChar = true;
                cir.setReturnValue(true);
                return;
            }
            // while the search box has them, every key is its own
            if (ChatApp.searchKey(key, scan, mods)) {
                cir.setReturnValue(true);
                return;
            }
            // Ctrl+C: the messages selected in the pane
            if (ChatApp.copyKey(key, mods, input)) {
                ChatKeys.swallowChar = true;
                cir.setReturnValue(true);
                return;
            }
            if (key == InputConstants.KEY_PAGEUP || key == InputConstants.KEY_PAGEDOWN) {
                ChatApp.page(ChatFrame.h, key == InputConstants.KEY_PAGEUP);
                cir.setReturnValue(true);
                return;
            }
        }
        if (key == InputConstants.KEY_TAB && Input.INSTANCE.ctrl() && Parley.active()) {
            DmTabs.cycle(Input.INSTANCE.shift() ? -1 : 1);
            ChatKeys.swallowChar = true;
            ChatKeys.shortcutUsed(input);
            cir.setReturnValue(true);
        }
        // Ctrl+1 for global, Ctrl+2 for local, Ctrl+3 to 9 for the players' tabs, on the number row or the keypad;
        // the digit is never typed, even with no tab that far
        int n = key >= InputConstants.KEY_1 && key <= InputConstants.KEY_9 ? key - InputConstants.KEY_0
                : key >= InputConstants.KEY_NUMPAD1 && key <= InputConstants.KEY_NUMPAD9 ? key - InputConstants.KEY_NUMPAD0 : 0;
        if (n > 0 && ChatKeys.ctrlOnly(mods) && Parley.active()) {
            DmTabs.jump(n);
            ChatKeys.swallowChar = true;
            ChatKeys.shortcutUsed(input);
            cir.setReturnValue(true);
        }
    }

    /** Enter on a message, not a command: sent, and the chat stays open for the next, as Discord's does. */
    //? if <1.21.9 {
    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void parley$sendAndStay(int key, int scan, int mods, CallbackInfoReturnable<Boolean> cir) {
    //?} else {
    /*@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void parley$sendAndStay(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        int key = event.key(), scan = Events.INSTANCE.scancode(event), mods = event.modifiers();
    *///?}
        if (key != InputConstants.KEY_RETURN && key != InputConstants.KEY_NUMPADENTER) return;
        String text = input.getValue().trim();
        if (!ChatApp.keepsOpen() || text.isEmpty() || text.startsWith("/")) return;
        // typing in the search or the player finder: Enter is theirs
        if (ChatApp.focusedBox() != null) return;
        handleChatInput(input.getValue(), true);
        if (Input.INSTANCE.screen() != (Object) this) {
            cir.setReturnValue(true);
            return;
        }
        input.setValue("");
        historyPos = minecraft.gui.getChat().getRecentChat().size();
        ChatApp.sent();
        cir.setReturnValue(true);
    }

    //? if <1.21 {
    @Inject(method = "handleChatInput", at = @At("HEAD"), cancellable = true)
    private void parley$sendToTab(String typed, boolean addToHistory, CallbackInfoReturnable<Boolean> cir) {
    //?} else {
    /*@Inject(method = "handleChatInput", at = @At("HEAD"), cancellable = true)
    private void parley$sendToTab(String typed, boolean addToHistory, CallbackInfo cir) {
    *///?}
        String text = typed.trim();
        // typed and sent by you: back from AFK
        if (!parley$corrected && !text.isEmpty()) Plugins.sent();
        // the config's replacements first: what is sent from here on, in a tab or not, is the corrected text
        if (!parley$corrected && !text.isEmpty() && Parley.active()) {
            String corrected = Replacements.outgoing(text);
            if (!corrected.equals(text)) {
                parley$corrected = true;
                try {
                    //? if <1.21 {
                    cir.setReturnValue(((ChatScreen) (Object) this).handleChatInput(corrected, addToHistory));
                    //?} else {
                    /*((ChatScreen) (Object) this).handleChatInput(corrected, addToHistory);
                    cir.cancel();
                    *///?}
                } finally {
                    parley$corrected = false;
                }
                return;
            }
        }
        Game.typed(text);
        // commands still run as typed; the rest goes where the open tab sends it
        if (text.isEmpty() || text.startsWith("/") || minecraft.player == null) return;
        String command = DmTabs.outgoing(text);
        if (command == null) return;
        if (addToHistory) minecraft.gui.getChat().addRecentChat(text);
        Game.sendCommand(command);
        //? if <1.21 {
        cir.setReturnValue(true);
        //?} else {
        /*cir.cancel();
        *///?}
    }
}
