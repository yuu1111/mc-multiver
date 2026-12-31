package example.v26_4_1.client.screen;

import example.client.screen.GreetingScreen;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class GreetingScreenImpl implements GreetingScreen {
    @Override
    public Screen build(Component title, int color) {
        return new Screen(title) {
            @Override
            public void extractRenderState(GuiGraphicsExtractor graphics) {
                super.extractRenderState(graphics);
                graphics.centeredText(font, this.title, width / 2, height / 2, color);
            }
        };
    }
}
