package dev.mce2e.legacy;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

public final class BridgeTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void gravity(GameTestHelper helper) {
        helper.setBlock(1, 1, 1, Blocks.STONE);
        helper.setBlock(1, 3, 1, Blocks.SAND);
        helper.succeedWhenBlockPresent(Blocks.SAND, 1, 2, 1);
    }
}
