package example.client.screen;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class LegacyGreetingScreen implements GreetingScreen {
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
