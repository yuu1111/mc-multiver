package example.common.client.screen;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public interface GreetingScreen {
    static Screen create(Component title, int color) {
        return GreetingScreenBinding.create().build(title, color);
    }

    Screen build(Component title, int color);
}
