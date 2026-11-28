package com.stonytark.magnetization.worldgen;

import com.mojang.serialization.Codec;
import com.stonytark.magnetization.registry.MagBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.core.Direction;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Procedural crater + meteorite_core placement. Replaces the bare single-block
 * meteorite spawn that worldgen used to drop. Each fired feature picks a radius
 * 3..5, carves a hemispherical bowl into the surface, paints the bowl interior
 * with magnetite + raw_magnetite + petrified_wood splashes, scatters impact
 * debris on the rim, and drops a {@link MagBlocks#METEORITE_CORE} at the
 * floor's centre.
 *
 * <p>Implementation choice: pure procedural Java rather than NBT templates
 * (the path Phase B's plan reserved for later). Templates give artist control
 * but force per-shape JSON; procedural keeps every meteorite shaped uniquely
 * from a single deterministic source. When NBT templates land we can switch
 * configured_feature/meteorite_core.json to a jigsaw + structure_set without
 * touching this class.
 */
public final class MeteoriteCraterFeature extends Feature<NoneFeatureConfiguration> {

    public MeteoriteCraterFeature(final Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(final FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        final WorldGenLevel level = ctx.level();
        final BlockPos origin = ctx.origin();
        final RandomSource rand = ctx.random();

        final int centreX = origin.getX();
        final int centreZ = origin.getZ();
        final int radius = 3 + rand.nextInt(3);
        final int radiusSq = radius * radius;
        // Check the whole debris envelope before consulting heightmaps in worldgen.
        final int reach = radius + 3;
        for (int x = (centreX - reach) >> 4; x <= (centreX + reach) >> 4; x++) {
            for (int z = (centreZ - reach) >> 4; z <= (centreZ + reach) >> 4; z++) {
                if (!level.hasChunk(x, z)) return false;
            }
        }
        final int centreY = terrainSurfaceY(level, centreX, centreZ);
        final List<Column> columns = new ArrayList<>();
        // Include a dry, solid collar: a shoreline must not open into the bowl.
        // Validate everything before any writes, including the floor's support.
        for (int dx = -radius - 1; dx <= radius + 1; dx++) {
            for (int dz = -radius - 1; dz <= radius + 1; dz++) {
                final int distSq = dx * dx + dz * dz;
                if (distSq > (radius + 1) * (radius + 1)) continue;
                final int x = centreX + dx;
                final int z = centreZ + dz;
                final int top = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
                final int ground = terrainSurfaceY(level, x, z);
                if (Math.abs(ground - centreY) > 2) return false;
                final float fraction = (float) Math.sqrt(distSq) / radius;
                final int depth = Math.max(1, Math.round((1f - fraction) * radius));
                final int floor = Math.min(ground - 1, centreY - depth);
                for (int y = centreY - radius - 1; y <= ground; y++) {
                    final BlockPos pos = new BlockPos(x, y, z);
                    if (level.isOutsideBuildHeight(pos) || !level.ensureCanWrite(pos)
                            || !isTerrain(level.getBlockState(pos))) return false;
                }
                for (int y = ground + 1; y <= top; y++) {
                    if (!level.ensureCanWrite(new BlockPos(x, y, z))) return false;
                }
                if (distSq <= radiusSq) columns.add(new Column(x, z, top, floor, fraction));
            }
        }
        // Excavate air above a single painted, supported floor instead of filling
        // the entire depression with ore. Shared elevation gives a readable bowl.
        for (Column col : columns) {
            for (int y = col.top; y > col.floor; y--) {
                level.setBlock(new BlockPos(col.x, y, col.z), Blocks.AIR.defaultBlockState(), 2);
            }
            level.setBlock(new BlockPos(col.x, col.floor, col.z), pickCraterFill(rand, col.fraction), 2);
        }

        // Pass 2 — impact debris on the rim. A handful of magnetite_ore /
        // petrified_wood / cobblestone surface scatters just beyond the bowl edge.
        final int debrisCount = 4 + rand.nextInt(4);
        for (int i = 0; i < debrisCount; i++) {
            final double theta = rand.nextDouble() * Math.PI * 2.0;
            final double r = radius + 1 + rand.nextDouble() * 2.0;
            final int rx = centreX + (int) Math.round(Math.cos(theta) * r);
            final int rz = centreZ + (int) Math.round(Math.sin(theta) * r);
            final int ry = terrainSurfaceY(level, rx, rz) + 1;
            final BlockPos debrisPos = new BlockPos(rx, ry, rz);
            final BlockPos support = debrisPos.below();
            final BlockState supportState = level.getBlockState(support);
            if (Math.abs(ry - 1 - centreY) <= 2 && !level.isOutsideBuildHeight(debrisPos)
                    && level.ensureCanWrite(debrisPos) && isCover(level.getBlockState(debrisPos))
                    && level.getBlockState(debrisPos.above()).isAir()
                    && isTerrain(supportState) && supportState.isFaceSturdy(level, support, Direction.UP)) {
                level.setBlock(debrisPos, pickDebris(rand), 2);
            }
        }

        // Pass 3 — the core itself, planted at the bowl floor's centre.
        // Sits on the supported centre floor, exposed in the depression.
        final BlockPos corePos = new BlockPos(centreX, centreY - (radius - 1), centreZ);
        level.setBlock(corePos, MagBlocks.METEORITE_CORE.get().defaultBlockState(), 2);
        return true;
    }

    private record Column(int x, int z, int top, int floor, float fraction) {}

    /** Ignore a short cover of grass/snow, but never descend through fluids or trees. */
    private static int terrainSurfaceY(WorldGenLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
        for (int cover = 0; cover < 4; cover++) {
            BlockPos pos = new BlockPos(x, y, z);
            if (level.isOutsideBuildHeight(pos)) break;
            BlockState state = level.getBlockState(pos);
            if (!isCover(state)) break;
            y--;
        }
        return y;
    }

    private static boolean isCover(BlockState state) {
        // Flowers are safe surface cover but are not universally marked replaceable.
        return state.getFluidState().isEmpty() && (state.isAir() || state.canBeReplaced()
                || state.is(BlockTags.FLOWERS));
    }

    private static boolean isTerrain(BlockState state) {
        return state.getFluidState().isEmpty() && (state.is(BlockTags.BASE_STONE_OVERWORLD)
                || state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.TERRACOTTA)
                || state.is(Blocks.GRAVEL) || state.is(net.neoforged.neoforge.common.Tags.Blocks.ORES)
                || state.is(MagBlocks.MAGNETITE_BLOCK.get()) || state.is(MagBlocks.RAW_MAGNETITE_BLOCK.get())
                || state.is(MagBlocks.HEMATITE_BLOCK.get()) || state.is(MagBlocks.MAGHEMITE_BLOCK.get())
                || state.is(MagBlocks.RAW_TITANOMAGNETITE_BLOCK.get()));
    }

    /** Block to put inside the carved bowl. Deeper / closer-to-centre columns
     *  favour magnetite/raw_magnetite (denser ore signature); outer columns
     *  fade to petrified_wood / cobblestone as the impact shock dissipates. */
    private static BlockState pickCraterFill(final RandomSource rand, final float distFrac) {
        final float roll = rand.nextFloat();
        if (distFrac < 0.5f) {
            // Core of the impact zone — mostly magnetic mass.
            if (roll < 0.55f) return MagBlocks.MAGNETITE_BLOCK.get().defaultBlockState();
            if (roll < 0.85f) return MagBlocks.RAW_MAGNETITE_BLOCK.get().defaultBlockState();
            return MagBlocks.PETRIFIED_WOOD.get().defaultBlockState();
        }
        // Outer rim — fade to mundane.
        if (roll < 0.35f) return MagBlocks.RAW_MAGNETITE_BLOCK.get().defaultBlockState();
        if (roll < 0.65f) return MagBlocks.PETRIFIED_WOOD.get().defaultBlockState();
        return Blocks.COBBLESTONE.defaultBlockState();
    }

    /** Surface debris flung outside the rim. Mostly magnetite ores, a sprinkle
     *  of petrified_wood as if vegetation got fossilised by the impact field. */
    private static BlockState pickDebris(final RandomSource rand) {
        final float roll = rand.nextFloat();
        if (roll < 0.5f) return MagBlocks.MAGNETITE_ORE.get().defaultBlockState();
        if (roll < 0.85f) return MagBlocks.PETRIFIED_WOOD.get().defaultBlockState();
        return Blocks.COBBLESTONE.defaultBlockState();
    }
}
