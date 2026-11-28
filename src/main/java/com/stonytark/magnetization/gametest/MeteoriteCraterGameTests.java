package com.stonytark.magnetization.gametest;

import com.stonytark.magnetization.registry.MagBlocks;
import com.stonytark.magnetization.worldgen.MeteoriteCraterFeature;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntBinaryOperator;

@GameTestHolder("magnetization_regressions")
@PrefixGameTestTemplate(false)
public final class MeteoriteCraterGameTests {
    private static final BlockPos ORIGIN = new BlockPos(0, 65, 0);

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void excavatesBowlWithSupportedCore(GameTestHelper helper) {
        for (int seed = 0; seed < 16; seed++) {
            Terrain terrain = new Terrain(helper, (x, z) -> 64, pos -> null);
            helper.assertTrue(place(helper, terrain, seed), "Flat terrain rejected");
            int radius = 3 + RandomSource.create(seed).nextInt(3);
            BlockPos core = new BlockPos(0, 64 - radius + 1, 0);
            helper.assertTrue(terrain.state(core).is(MagBlocks.METEORITE_CORE.get()), "Core moved away from floor");
            helper.assertTrue(!terrain.state(core.below()).isAir(), "Unsupported core");
            helper.assertTrue(terrain.state(core.above()).isAir(), "Core is buried in a solid fill");
            helper.assertTrue(terrain.state(new BlockPos(1, 64, 0)).isAir(), "Impact did not excavate surface");
            helper.assertTrue(terrain.writes.values().stream().filter(BlockState::isAir).count() > 20,
                    "Missing crater depression");
            assertSupportedDebris(helper, terrain);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void gentleSlopesAndDryShoreDebrisStayGrounded(GameTestHelper helper) {
        for (int seed = 0; seed < 16; seed++) {
            Terrain slope = new Terrain(helper, (x, z) -> 64 + Integer.signum(x), pos -> null);
            helper.assertTrue(place(helper, slope, seed), "Gentle slope rejected");
            assertSupportedDebris(helper, slope);
            // Water outside the mandatory dry collar can coexist with the crater,
            // but must never receive debris (even when selected by the scatter).
            int radius = 3 + RandomSource.create(seed).nextInt(3);
            Terrain shore = new Terrain(helper, (x, z) -> 64, pos ->
                    pos.getX() >= radius + 2 && pos.getY() == 64 ? Blocks.WATER.defaultBlockState() : null);
            helper.assertTrue(place(helper, shore, seed), "Dry crater near shoreline rejected");
            helper.assertTrue(shore.writes.keySet().stream().noneMatch(p -> p.getX() >= radius + 2),
                    "Debris placed on water");
            assertSupportedDebris(helper, shore);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void unsafeTerrainRejectedBeforeMutation(GameTestHelper helper) {
        Terrain[] cases = {
                new Terrain(helper, (x, z) -> x > 0 ? 60 : 64, pos -> null),
                new Terrain(helper, (x, z) -> 64, pos -> pos.getX() == 1 && pos.getY() == 64
                        ? Blocks.WATER.defaultBlockState() : null),
                new Terrain(helper, (x, z) -> 64, pos -> pos.getY() == 62 ? Blocks.AIR.defaultBlockState() : null),
                new Terrain(helper, (x, z) -> 1, pos -> null),
                new Terrain(helper, (x, z) -> 64, pos -> pos.getX() == 1 && pos.getY() == 64
                        ? Blocks.CHEST.defaultBlockState() : null)
        };
        for (Terrain terrain : cases) {
            helper.assertTrue(!place(helper, terrain, 0), "Unsafe terrain accepted");
            helper.assertTrue(terrain.writes.isEmpty(), "Rejected attempt mutated world");
        }
        Terrain missing = new Terrain(helper, (x, z) -> 64, pos -> null);
        missing.available = false;
        helper.assertTrue(!place(helper, missing, 0) && missing.writes.isEmpty(), "Unavailable chunks mutated");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void acceptsNativeMineralsAndClearsShortVegetation(GameTestHelper helper) {
        for (var block : new net.minecraft.world.level.block.Block[]{
                MagBlocks.MAGNETITE_BLOCK.get(), MagBlocks.RAW_MAGNETITE_BLOCK.get(),
                MagBlocks.HEMATITE_BLOCK.get(), MagBlocks.MAGHEMITE_BLOCK.get(),
                MagBlocks.RAW_TITANOMAGNETITE_BLOCK.get(), MagBlocks.MAGNETITE_ORE.get(),
                MagBlocks.MAGHEMITE_ORE.get(), MagBlocks.HEMATITE_ORE.get(), MagBlocks.TITANOMAGNETITE_ORE.get(),
                MagBlocks.PYRRHOTITE_ORE.get(), MagBlocks.LITHIUM_ORE.get(), MagBlocks.BASTNASITE_ORE.get(),
                MagBlocks.MONAZITE_ORE.get(), MagBlocks.COBALTITE_ORE.get(), MagBlocks.BORAX_ORE.get(),
                MagBlocks.DEEPSLATE_MAGNETITE_ORE.get(), Blocks.COAL_ORE}) {
            Terrain nativeTerrain = new Terrain(helper, (x, z) -> 64,
                    pos -> pos.getY() <= 64 ? block.defaultBlockState() : null);
            helper.assertTrue(place(helper, nativeTerrain, 0), "Native mineral terrain rejected: " + block);
        }
        for (var plant : new net.minecraft.world.level.block.Block[]{Blocks.SHORT_GRASS, Blocks.DANDELION, Blocks.SNOW}) {
            Terrain grassy = new Terrain(helper, (x, z) -> 65,
                    pos -> pos.getY() == 65 ? plant.defaultBlockState() : null);
            helper.assertTrue(place(helper, grassy, 0), "Short vegetation prevented crater: " + plant);
            helper.assertTrue(grassy.state(new BlockPos(0, 65, 0)).isAir(), "Vegetation left floating above bowl");
        }
        helper.succeed();
    }

    private static boolean place(GameTestHelper helper, Terrain terrain, int seed) {
        return new MeteoriteCraterFeature(NoneFeatureConfiguration.CODEC).place(NoneFeatureConfiguration.INSTANCE,
                terrain.level, helper.getLevel().getChunkSource().getGenerator(), RandomSource.create(seed), ORIGIN);
    }

    private static void assertSupportedDebris(GameTestHelper helper, Terrain terrain) {
        terrain.writes.forEach((pos, state) -> {
            if (!state.isAir() && pos.getY() > terrain.top.applyAsInt(pos.getX(), pos.getZ())) {
                helper.assertTrue(!terrain.state(pos.below()).isAir()
                        && terrain.state(pos.below()).getFluidState().isEmpty(), "Floating/wet debris");
            }
        });
    }

    private static final class Terrain {
        final Map<BlockPos, BlockState> writes = new HashMap<>();
        final IntBinaryOperator top;
        final Function<BlockPos, BlockState> override;
        final WorldGenLevel level;
        boolean available = true;

        BlockState state(BlockPos pos) {
            if (writes.containsKey(pos)) return writes.get(pos);
            BlockState custom = override.apply(pos);
            return custom != null ? custom : pos.getY() <= top.applyAsInt(pos.getX(), pos.getZ())
                    ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }

        Terrain(GameTestHelper helper, IntBinaryOperator top, Function<BlockPos, BlockState> override) {
            this.top = top;
            this.override = override;
            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                    new Class<?>[]{WorldGenLevel.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "hasChunk" -> available;
                        case "ensureCanWrite" -> true;
                        case "getHeight" -> top.applyAsInt((Integer) args[1], (Integer) args[2]) + 1;
                        case "isOutsideBuildHeight" -> ((BlockPos) args[0]).getY() < 0 || ((BlockPos) args[0]).getY() >= 256;
                        case "getBlockState" -> state((BlockPos) args[0]);
                        case "setBlock" -> {
                            writes.put(((BlockPos) args[0]).immutable(), (BlockState) args[1]);
                            yield true;
                        }
                        default -> method.invoke(helper.getLevel(), args);
                    });
        }
    }
}
