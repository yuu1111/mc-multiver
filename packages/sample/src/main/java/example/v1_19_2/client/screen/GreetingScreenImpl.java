package example.v1_19_2.client.screen;

import example.client.screen.GreetingScreen;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class GreetingScreenImpl implements GreetingScreen {
    @Override
    public Screen build(Component title, int color) {
        return new Screen(title) {
            @Override
            public void render(PoseStack pose, int mouseX, int mouseY, float partialTick) {
                super.render(pose, mouseX, mouseY, partialTick);
                drawCenteredString(pose, font, this.title, width / 2, height / 2, color);
            }
        };
    }
}
