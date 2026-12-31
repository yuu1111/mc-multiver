package example.v1_15_2.client.screen;

import example.client.screen.GreetingScreen;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class GreetingScreenImpl implements GreetingScreen {
    @Override
    public Screen build(Component title, int color) {
        return new Screen(title) {
            @Override
            public void render(int mouseX, int mouseY, float partialTick) {
                super.render(mouseX, mouseY, partialTick);
                drawCenteredString(font, this.title.getString(), width / 2, height / 2, color);
            }
        };
    }
}
