package dev.parley.chat;

import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.function.Predicate;

/** What the chat (ChatComponentMixin) also tells and does. */
public interface ChatAccess {
    /** The message drawn at this point of the screen, null if none. */
    GuiMessage parley$messageAt(double x, double y);

    /** The chat's messages, newest first. */
    List<GuiMessage> parley$messages();

    /** Takes these messages out of the chat, redrawn without them. */
    void parley$remove(Predicate<GuiMessage> which);

    static ChatAccess get() {
        return (ChatAccess) Minecraft.getInstance().gui.getChat();
    }
}
