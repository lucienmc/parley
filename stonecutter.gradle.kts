plugins {
    id("dev.kikugie.stonecutter")
    id("org.jetbrains.kotlin.jvm") apply false
}

// The version src/ is written for. Switch back to 1.20.1 before committing: build.gradle builds src/ as it is.
stonecutter active "1.20.1"

// What moved or was renamed in the game, rewritten where a whole name or import is all that changed. Anything
// more is a version block in the code, or a helper in compat/ (Game) or in Pane.
stonecutter parameters {
    replacements {
        string(current.parsed >= "1.21.11") {
            replace("ResourceLocation", "Identifier")
        }
        regex(current.parsed >= "1.21.11") {
            replace("import net\\.minecraft\\.Util\\b", "import net.minecraft.util.Util", "import net\\.minecraft\\.util\\.Util\\b", "import net.minecraft.Util")
        }
        // Kotlin draws with 1.20.1's GuiGraphics; where the game's is not that, with Pane's (dev.pane.compat)
        regex(current.parsed < "1.20" || current.parsed >= "1.21.6") {
            include("**/*.kt")
            replace(
                "import net\\.minecraft\\.client\\.gui\\.GuiGraphics\\b", "import dev.pane.compat.GuiGraphics",
                "import dev\\.pane\\.compat\\.GuiGraphics\\b", "import net.minecraft.client.gui.GuiGraphics",
            )
        }
        // authlib's GameProfile is a record from 1.21.9
        regex(current.parsed >= "1.21.9") {
            include("**/*.kt")
            replace("profile\\.name\\b(?!\\()", "profile.name()", "profile\\.name\\(\\)", "profile.name")
        }
        regex(current.parsed >= "1.21.9") {
            include("**/*.kt")
            replace("profile\\.id\\b(?!\\()", "profile.id()", "profile\\.id\\(\\)", "profile.id")
        }
        regex(current.parsed >= "1.21.9") {
            include("**/*.java")
            replace("getProfile\\(\\)\\.getName\\(\\)", "getProfile().name()", "getProfile\\(\\)\\.name\\(\\)", "getProfile().getName()")
        }
        string(current.parsed >= "26") {
            replace("ClientCommandManager", "ClientCommands")
        }
        // 26: the chat's messages in client.multiplayer.chat, the chat and the player list on the Gui's Hud
        regex(current.parsed >= "26") {
            replace("import net\\.minecraft\\.client\\.GuiMessage\\b", "import net.minecraft.client.multiplayer.chat.GuiMessage", "import net\\.minecraft\\.client\\.multiplayer\\.chat\\.GuiMessage\\b", "import net.minecraft.client.GuiMessage")
        }
        regex(current.parsed >= "26") {
            replace("import net\\.minecraft\\.client\\.GuiMessageTag\\b", "import net.minecraft.client.multiplayer.chat.GuiMessageTag", "import net\\.minecraft\\.client\\.multiplayer\\.chat\\.GuiMessageTag\\b", "import net.minecraft.client.GuiMessageTag")
        }
        regex(current.parsed >= "26") {
            include("**/*.kt")
            replace("\\.gui\\.(chat|tabList|guiTicks|setOverlayMessage)\\b", ".gui.hud.$1", "\\.gui\\.hud\\.(chat|tabList|guiTicks|setOverlayMessage)\\b", ".gui.$1")
        }
        // 26: visit(consumer, style) is visitUnbounded, and visit takes a value to stop at
        regex(current.parsed >= "26") {
            include("**/*.kt")
            replace("\\.visit(<\\w+>)?\\(\\{", ".visitUnbounded$1({", "\\.visitUnbounded(<\\w+>)?\\(\\{", ".visit$1({")
        }
        regex(current.parsed >= "26") {
            include("**/*.kt")
            replace("return@visit\\b", "return@visitUnbounded", "return@visitUnbounded\\b", "return@visit")
        }
        regex(current.parsed >= "26") {
            include("**/*.java")
            replace("\\.gui\\.get(Chat|GuiTicks|TabList)\\(\\)", ".gui.hud.get$1()", "\\.gui\\.hud\\.get(Chat|GuiTicks|TabList)\\(\\)", ".gui.get$1()")
        }
    }
}
