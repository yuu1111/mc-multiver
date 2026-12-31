package example.v1_12_2.client.screen;

import example.client.screen.GreetingScreen;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.text.ITextComponent;

public final class GreetingScreenImpl implements GreetingScreen {
    @Override
    public GuiScreen build(ITextComponent title, int color) {
        return new GuiScreen() {
            @Override
            public void drawScreen(int mouseX, int mouseY, float partialTick) {
                super.drawScreen(mouseX, mouseY, partialTick);
                drawCenteredString(fontRenderer, title.getUnformattedText(), width / 2, height / 2, color);
            }
        };
    }
}
