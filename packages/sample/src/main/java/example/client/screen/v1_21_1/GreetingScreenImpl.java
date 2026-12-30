package example.client.screen.v1_21_1;

import example.client.screen.GreetingScreen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class GreetingScreenImpl implements GreetingScreen {
    @Override
    public Screen build(Component title, int color) {
        return new Screen(title) {
            @Override
            public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                super.render(graphics, mouseX, mouseY, partialTick);
                graphics.drawCenteredString(font, this.title, width / 2, height / 2, color);
            }
        };
    }
}
