package com.stonytark.magnetization.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.GeodeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.GeodeConfiguration;

/** Keeps the complete End geode, including its cracks, buried in native terrain. */
public final class EndHelium3GeodeFeature extends GeodeFeature {
    public EndHelium3GeodeFeature() {
        super(GeodeConfiguration.CODEC);
    }

    @Override
    public boolean place(final FeaturePlaceContext<GeodeConfiguration> context) {
        final var level = context.level();
        final var config = context.config();
        final BlockPos min = context.origin().offset(config.minGenOffset - 1,
                config.minGenOffset - 1, config.minGenOffset - 1);
        final BlockPos max = context.origin().offset(config.maxGenOffset + 1,
                config.maxGenOffset + 1, config.maxGenOffset + 1);
        if (level.isOutsideBuildHeight(min) || level.isOutsideBuildHeight(max)) return false;

        // Check availability before any block read; do not load neighboring chunks.
        for (int x = min.getX() >> 4; x <= max.getX() >> 4; x++) {
            for (int z = min.getZ() >> 4; z <= max.getZ() >> 4; z++) {
                if (!level.hasChunk(x, z)) return false;
            }
        }
        // No writes or random draws until containment has passed in its entirety.
        for (final BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (!level.getBlockState(pos).is(Blocks.END_STONE)) return false;
        }
        return super.place(context);
    }
}
