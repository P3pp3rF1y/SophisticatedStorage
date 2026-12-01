package net.p3pp3rf1y.sophisticatedstorage.block;

import com.electronwill.nightconfig.core.CommentedConfig;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.upgrades.stack.StackUpgradeItem;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Constructor;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class TankSplitPlanTest {
	@BeforeAll
	static void bootstrapMinecraft() throws ReflectiveOperationException {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		CommentedConfig config = CommentedConfig.inMemory();
		Config.SERVER_SPEC.correct(config);
		Constructor<?> constructor = Class.forName("net.neoforged.fml.config.LoadedConfig").getDeclaredConstructor(CommentedConfig.class, Path.class,
				ModConfig.class);
		constructor.setAccessible(true);
		Config.SERVER_SPEC.acceptConfig((IConfigSpec.ILoadedConfig) constructor.newInstance(config, null, null));
		CommentedConfig commonConfig = CommentedConfig.inMemory();
		Config.COMMON_SPEC.correct(commonConfig);
		Config.COMMON_SPEC.acceptConfig((IConfigSpec.ILoadedConfig) constructor.newInstance(commonConfig, null, null));
		ModItems.STACK_UPGRADE_TIER_1.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModItems.STACK_UPGRADE_TIER_2.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModItems.PUMP_UPGRADE.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
	}

	@AfterAll
	static void unloadServerConfig() {
		Config.SERVER_SPEC.acceptConfig(null);
		Config.COMMON_SPEC.acceptConfig(null);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("acceptedSplitScenarios")
	void createAcceptsSupportedSplitsAndConservesContents(SplitParams params) {
		List<ItemStack> upgrades = params.upgrades();

		TankSplitPlan plan = TankSplitPlan
				.create(TankTier.IRON, params.height(), params.brokenIndex(), params.capacity(), params.amount(), params.gas(), upgrades).orElseThrow();

		assertEquals(params.expectedFluid(), plan.fluid());
		assertConservesContentsAndFits(TankTier.IRON, params.height(), params.brokenIndex(), params.amount(), upgrades, plan);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("rejectedSplitScenarios")
	void createRejectsSplitsNeedingUpgradesInMultipleDestinations(RejectedSplitParams params) {
		List<ItemStack> upgrades = List.of(new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()), new ItemStack(ModItems.PUMP_UPGRADE.get()));

		Optional<TankSplitPlan> plan = TankSplitPlan.create(TankTier.IRON, 3, 1, 96000, params.amount(), params.gas(), upgrades);

		assertTrue(plan.isEmpty());
	}

	@ParameterizedTest
	@EnumSource(TankTier.class)
	void createRetainsRequiredUpgradeForEveryTier(TankTier tier) {
		int amount = tier.capacity(1, 1) + 1;
		List<ItemStack> upgrades = List.of(new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));

		TankSplitPlan plan = TankSplitPlan.create(tier, 3, 1, tier.capacity(3, 2), amount, false, upgrades).orElseThrow();

		assertEquals(new TankFluidPartition(amount, 0, 0), plan.fluid());
		assertEquals(1, plan.lowerUpgrades().size());
		assertTrue(ItemStack.isSameItemSameComponents(upgrades.getFirst(), plan.lowerUpgrades().getFirst()));
		assertConservesContentsAndFits(tier, 3, 1, amount, upgrades, plan);
	}

	private static void assertConservesContentsAndFits(TankTier tier, int height, int brokenIndex, int amount, List<ItemStack> upgrades, TankSplitPlan plan) {
		assertEquals(amount, (long) plan.fluid().lower() + plan.fluid().dropped() + plan.fluid().upper());
		List<ItemStack> all = Stream.of(plan.lowerUpgrades(), plan.droppedUpgrades(), plan.upperUpgrades(), plan.ejectedUpgrades()).flatMap(List::stream)
				.toList();
		assertEquals(upgrades.stream().filter(upgrade -> !upgrade.isEmpty()).count(), all.size());
		for (ItemStack upgrade : upgrades) {
			if (!upgrade.isEmpty()) {
				assertEquals(upgrades.stream().filter(candidate -> ItemStack.isSameItemSameComponents(upgrade, candidate)).mapToInt(ItemStack::getCount).sum(),
						all.stream().filter(candidate -> ItemStack.isSameItemSameComponents(upgrade, candidate)).mapToInt(ItemStack::getCount).sum());
			}
		}
		assertFits(tier, brokenIndex, plan.fluid().lower(), plan.lowerUpgrades());
		assertFits(tier, 1, plan.fluid().dropped(), plan.droppedUpgrades());
		assertFits(tier, height - brokenIndex - 1, plan.fluid().upper(), plan.upperUpgrades());
	}

	private static Stream<SplitParams> acceptedSplitScenarios() {
		return Stream.of(new SplitParams("empty single block", 1, 0, 0, 0, false, new TankFluidPartition(0, 0, 0)),
				new SplitParams("one unit in single block", 1, 0, 1, 0, false, new TankFluidPartition(0, 1, 0)),
				new SplitParams("full single block", 1, 0, 16000, 0, false, new TankFluidPartition(0, 16000, 0)),
				new SplitParams("bottom liquid break", 3, 0, 32001, 0, false, new TankFluidPartition(0, 16000, 16001)),
				new SplitParams("middle liquid break", 3, 0, 20000, 1, false, new TankFluidPartition(16000, 4000, 0)),
				new SplitParams("top liquid break", 3, 0, 32001, 2, false, new TankFluidPartition(32000, 1, 0)),
				new SplitParams("bottom gas break", 3, 0, 20000, 0, true, new TankFluidPartition(0, 0, 20000)),
				new SplitParams("middle gas break", 3, 0, 20000, 1, true, new TankFluidPartition(0, 4000, 16000)),
				new SplitParams("top gas break", 3, 0, 20000, 2, true, new TankFluidPartition(4000, 16000, 0)),
				new SplitParams("full two-block liquid tank", 2, 0, 32000, 1, false, new TankFluidPartition(16000, 16000, 0)),
				new SplitParams("full four-block gas tank", 4, 0, 64000, 0, true, new TankFluidPartition(0, 16000, 48000)),
				new SplitParams("full maximum-height tank", 5, 0, 80000, 2, false, new TankFluidPartition(32000, 16000, 32000)),
				new SplitParams("lower just below base capacity", 3, 1, 15999, 1, false, new TankFluidPartition(15999, 0, 0)),
				new SplitParams("lower at base capacity", 3, 1, 16000, 1, false, new TankFluidPartition(16000, 0, 0)),
				new SplitParams("lower just above base capacity", 3, 1, 16001, 1, false, new TankFluidPartition(16001, 0, 0)),
				new SplitParams("upper needs upgrade for gas", 3, 1, 16001, 1, true, new TankFluidPartition(0, 0, 16001)),
				new SplitParams("dropped block needs upgrade for liquid", 3, 1, 16001, 0, false, new TankFluidPartition(0, 16001, 0)),
				new SplitParams("dropped block needs upgrade for gas", 3, 1, 16001, 2, true, new TankFluidPartition(0, 16001, 0)),
				new SplitParams("second destination at base capacity", 3, 1, 48000, 1, false, new TankFluidPartition(32000, 16000, 0)),
				new SplitParams("lower needs two combined upgrades", 3, 2, 60000, 1, false, new TankFluidPartition(60000, 0, 0)),
				new SplitParams("upper needs two combined upgrades", 3, 2, 60000, 1, true, new TankFluidPartition(0, 0, 60000)),
				new SplitParams("full single block needs two upgrades", 1, 2, 64000, 0, false, new TankFluidPartition(0, 64000, 0)));
	}

	private static Stream<RejectedSplitParams> rejectedSplitScenarios() {
		return Stream.of(new RejectedSplitParams("lower and dropped both need upgrades", 48001, false),
				new RejectedSplitParams("upper and dropped both need upgrades", 48001, true),
				new RejectedSplitParams("all destinations need upgrades", 96000, false));
	}

	private record SplitParams(String name, int height, int stackCount, int amount, int brokenIndex, boolean gas, TankFluidPartition expectedFluid) {
		int capacity() {
			return TankTier.IRON.capacity(height, Math.pow(2, stackCount));
		}

		List<ItemStack> upgrades() {
			List<ItemStack> upgrades = new ArrayList<>();
			for (int slot = 0; slot < stackCount; slot++) {
				upgrades.add(new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
			}
			if (upgrades.size() < TankTier.IRON.upgradeSlots()) {
				upgrades.add(new ItemStack(ModItems.PUMP_UPGRADE.get()));
			}
			return upgrades;
		}

		@Override
		public String toString() {
			return name;
		}
	}

	private record RejectedSplitParams(String name, int amount, boolean gas) {
		@Override
		public String toString() {
			return name;
		}
	}

	private static void assertFits(TankTier tier, int height, int amount, List<ItemStack> upgrades) {
		double multiplier = upgrades.stream()
				.filter(stack -> stack.getItem() instanceof StackUpgradeItem && stack.getOrDefault(ModCoreDataComponents.ENABLED, true))
				.mapToDouble(stack -> ((StackUpgradeItem) stack.getItem()).getStackSizeMultiplier()).reduce(1, (a, b) -> a * b);
		assertTrue(amount >= 0);
		assertTrue(height == 0 ? amount == 0 : amount <= tier.capacity(height, multiplier), "Fluid must fit the destination's enabled upgrades");
	}

	@Test
	void createRejectsSplitsRequiringTheSameStackUpgradeTwice() {
		List<ItemStack> upgrades = List.of(new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));

		Optional<TankSplitPlan> plan = TankSplitPlan.create(TankTier.WOOD, 3, 1, 48000, 48000, false, upgrades);

		assertTrue(plan.isEmpty());
	}

	@Test
	void createTransfersOnlyRequiredStackAndEjectsOtherUpgradesOnPrimaryBreak() {
		ItemStack stack = new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get());
		ItemStack pump = new ItemStack(ModItems.PUMP_UPGRADE.get());

		TankSplitPlan plan = TankSplitPlan.create(TankTier.IRON, 3, 0, 96000, 30000, false, List.of(stack, pump)).orElseThrow();

		assertEquals(30000, plan.fluid().dropped());
		assertEquals(1, plan.droppedUpgrades().size());
		assertTrue(ItemStack.isSameItemSameComponents(stack, plan.droppedUpgrades().getFirst()));
		assertEquals(1, plan.ejectedUpgrades().size());
		assertTrue(ItemStack.isSameItemSameComponents(pump, plan.ejectedUpgrades().getFirst()));
		assertTrue(plan.upperUpgrades().isEmpty());
	}

	@Test
	void createKeepsNonRequiredUpgradesOnOriginalLowerPrimary() {
		ItemStack pump = new ItemStack(ModItems.PUMP_UPGRADE.get());
		ItemStack stack = new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get());

		TankSplitPlan plan = TankSplitPlan.create(TankTier.IRON, 3, 1, 96000, 1000, false, List.of(stack, pump)).orElseThrow();

		assertEquals(1000, plan.fluid().lower());
		assertEquals(2, plan.lowerUpgrades().size());
		assertTrue(plan.droppedUpgrades().isEmpty());
		assertTrue(plan.upperUpgrades().isEmpty());
		assertTrue(plan.ejectedUpgrades().isEmpty());
	}

	@Test
	void createRejectsSplitWhenRequiredStackUpgradeIsDisabled() {
		ItemStack stack = new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get());
		stack.set(ModCoreDataComponents.ENABLED.get(), false);

		Optional<TankSplitPlan> plan = TankSplitPlan.create(TankTier.IRON, 1, 0, 32000, 16001, false, List.of(stack));

		assertTrue(plan.isEmpty());
	}

	@Test
	void createRejectsSplitWhenAvailableStackMultiplierIsInsufficient() {
		ItemStack stack = new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get());

		Optional<TankSplitPlan> plan = TankSplitPlan.create(TankTier.IRON, 1, 0, 64000, 32001, false, List.of(stack));

		assertTrue(plan.isEmpty());
	}

	@Test
	void createSelectsSmallestSufficientMultiplierForEqualUpgradeCounts() {
		ItemStack stronger = new ItemStack(ModItems.STACK_UPGRADE_TIER_2.get());
		ItemStack weaker = new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get());
		List<ItemStack> upgrades = List.of(stronger, weaker);

		TankSplitPlan plan = TankSplitPlan.create(TankTier.IRON, 3, 0, 384000, 30000, false, upgrades).orElseThrow();

		assertEquals(1, plan.droppedUpgrades().size());
		assertTrue(ItemStack.isSameItemSameComponents(weaker, plan.droppedUpgrades().getFirst()));
		assertEquals(1, plan.ejectedUpgrades().size());
		assertTrue(ItemStack.isSameItemSameComponents(stronger, plan.ejectedUpgrades().getFirst()));
		assertConservesContentsAndFits(TankTier.IRON, 3, 0, 30000, upgrades, plan);
	}

	@Test
	void createPrefersOneSufficientUpgradeOverTwoCombinedUpgrades() {
		ItemStack weaker = new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get());
		ItemStack stronger = new ItemStack(ModItems.STACK_UPGRADE_TIER_2.get());
		List<ItemStack> upgrades = List.of(weaker, weaker.copy(), stronger);

		TankSplitPlan plan = TankSplitPlan.create(TankTier.GOLD, 1, 0, 512000, 100000, false, upgrades).orElseThrow();

		assertEquals(1, plan.droppedUpgrades().size());
		assertTrue(ItemStack.isSameItemSameComponents(stronger, plan.droppedUpgrades().getFirst()));
		assertEquals(2, plan.ejectedUpgrades().size());
		assertTrue(plan.ejectedUpgrades().stream().allMatch(upgrade -> ItemStack.isSameItemSameComponents(weaker, upgrade)));
		assertConservesContentsAndFits(TankTier.GOLD, 1, 0, 100000, upgrades, plan);
	}

	@Test
	void createIgnoresEmptyUpgradeSlots() {
		ItemStack stack = new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get());
		List<ItemStack> upgrades = List.of(ItemStack.EMPTY, stack);

		TankSplitPlan plan = TankSplitPlan.create(TankTier.IRON, 3, 0, 96000, 30000, false, upgrades).orElseThrow();

		assertEquals(1, plan.droppedUpgrades().size());
		assertTrue(ItemStack.isSameItemSameComponents(stack, plan.droppedUpgrades().getFirst()));
		assertConservesContentsAndFits(TankTier.IRON, 3, 0, 30000, upgrades, plan);
	}
}
