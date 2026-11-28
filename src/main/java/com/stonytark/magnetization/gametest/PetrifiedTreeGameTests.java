package com.stonytark.magnetization.gametest;

import com.stonytark.magnetization.Magnetization;
import com.stonytark.magnetization.registry.MagBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

@GameTestHolder("magnetization_regressions")
@PrefixGameTestTemplate(false)
public final class PetrifiedTreeGameTests {
    /** Exercise actual decoded placers on open, level ground without changing other test arenas. */
    @GameTest(template = "empty", timeoutTicks = 100)
    @SuppressWarnings("unchecked")
    public static void bareBranchesAndOrientedGrain(GameTestHelper helper) {
        helper.assertTrue(MagBlocks.PETRIFIED_WOOD.get().defaultBlockState().getValue(RotatedPillarBlock.AXIS)
                == Direction.Axis.Y, "Legacy wood must default to upright grain");
        int horizontalBranches = 0;
        for (String id : new String[]{"petrified_tree_large", "petrified_tree", "petrified_tree_bush", "petrified_stump"}) {
            var feature = helper.getLevel().registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE)
                    .get(Magnetization.id(id));
            var config = (TreeConfiguration) feature.config();
            for (int seed = 0; seed < 32; seed++) {
                Map<BlockPos, BlockState> wood = new HashMap<>();
                WorldGenLevel terrain = (WorldGenLevel) Proxy.newProxyInstance(
                        WorldGenLevel.class.getClassLoader(), new Class<?>[]{WorldGenLevel.class},
                        (proxy, method, args) -> switch (method.getName()) {
                            case "getBlockState" -> wood.getOrDefault((BlockPos) args[0], ((BlockPos) args[0]).getY() < 64
                                    ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState());
                            case "isStateAtPosition" -> ((Predicate<BlockState>) args[1]).test(wood.getOrDefault(
                                    (BlockPos) args[0], ((BlockPos) args[0]).getY() < 64
                                            ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState()));
                            case "isFluidAtPosition" -> ((Predicate<net.minecraft.world.level.material.FluidState>) args[1])
                                    .test(Blocks.AIR.defaultBlockState().getFluidState());
                            case "getBlockEntity" -> Optional.empty();
                            case "getHeightmapPos" -> new BlockPos(((BlockPos) args[1]).getX(), 64, ((BlockPos) args[1]).getZ());
                            default -> method.invoke(helper.getLevel(), args);
                        });
                var random = RandomSource.create(seed);
                int height = config.trunkPlacer.getTreeHeight(random);
                var attachments = config.trunkPlacer.placeTrunk(terrain,
                        (pos, state) -> wood.put(pos.immutable(), state), random, height, new BlockPos(0, 64, 0), config);
                helper.assertTrue(wood.values().stream().anyMatch(s -> s.is(MagBlocks.PETRIFIED_WOOD.get())),
                        "Missing trunk: " + id);
                horizontalBranches += (int) wood.values().stream().filter(s -> s.is(MagBlocks.PETRIFIED_WOOD.get())
                        && s.getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Y).count();
                Map<BlockPos, BlockState> foliage = new HashMap<>();
                var setter = new FoliagePlacer.FoliageSetter() {
                    public void set(BlockPos pos, BlockState state) { foliage.put(pos.immutable(), state); }
                    public boolean isSet(BlockPos pos) { return foliage.containsKey(pos); }
                };
                for (var attachment : attachments) {
                    config.foliagePlacer.createFoliage(terrain, setter, random, config, height, attachment,
                            config.foliagePlacer.foliageHeight(random, height, config),
                            config.foliagePlacer.foliageRadius(random, height));
                }
                helper.assertTrue(foliage.size() <= attachments.size(), "Solid wood canopy returned: " + id);
                helper.assertTrue(foliage.keySet().stream().allMatch(pos -> attachments.stream()
                        .anyMatch(a -> a.pos().equals(pos))), "Foliage extends beyond bare branch tip: " + id);
            }
        }
        helper.assertTrue(horizontalBranches > 32, "Large trees lost oriented exposed branches");
        helper.succeed();
    }
}
