package net.p3pp3rf1y.sophisticatedstorage.crafting;

import net.minecraft.SharedConstants;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedstorage.block.TankBlock;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import net.p3pp3rf1y.sophisticatedstorage.item.ChestBlockItem;
import net.p3pp3rf1y.sophisticatedstorage.item.TankBlockItem;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class StorageTierUpgradeRecipeTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@ParameterizedTest
	@MethodSource("singleChestEligibilityCases")
	void matchesShapedSingleChestRecipeOnlyWhenUnlinkedOrPrimary(String endpoint, ItemStack chest, boolean expected) {
		StorageTierUpgradeRecipe recipe = new StorageTierUpgradeRecipe(shaped(chest));
		CraftingInput input = CraftingInput.of(1, 1, List.of(chest));

		boolean matches = recipe.matches(input, null);

		assertEquals(expected, matches);
	}

	@ParameterizedTest
	@MethodSource("singleChestEligibilityCases")
	void matchesShapelessSingleChestRecipeOnlyWhenUnlinkedOrPrimary(String endpoint, ItemStack chest, boolean expected) {
		StorageTierUpgradeShapelessRecipe recipe = new StorageTierUpgradeShapelessRecipe(shapeless(chest));
		CraftingInput input = CraftingInput.of(1, 1, List.of(chest));

		boolean matches = recipe.matches(input, null);

		assertEquals(expected, matches);
	}

	@ParameterizedTest
	@MethodSource("doubleChestEligibilityCases")
	void matchesShapedDoubleChestRecipeOnlyWhenUnlinkedOrPrimary(String endpoint, ItemStack chest, boolean expected) {
		DoubleChestTierUpgradeRecipe recipe = new DoubleChestTierUpgradeRecipe(shaped(chest));
		CraftingInput input = CraftingInput.of(1, 1, List.of(chest));

		boolean matches = recipe.matches(input, null);

		assertEquals(expected, matches);
	}

	@ParameterizedTest
	@MethodSource("doubleChestEligibilityCases")
	void matchesShapelessDoubleChestRecipeOnlyWhenUnlinkedOrPrimary(String endpoint, ItemStack chest, boolean expected) {
		DoubleChestTierUpgradeShapelessRecipe recipe = new DoubleChestTierUpgradeShapelessRecipe(shapeless(chest));
		CraftingInput input = CraftingInput.of(1, 1, List.of(chest));

		boolean matches = recipe.matches(input, null);

		assertEquals(expected, matches);
	}

	@Test
	void assembleShapedRejectsSecondarySingleChestEndpoints() {
		ItemStack chest = secondaryChest(singleChest());
		StorageTierUpgradeRecipe recipe = new StorageTierUpgradeRecipe(shaped(chest));
		CraftingInput input = CraftingInput.of(1, 1, List.of(chest));

		ItemStack result = recipe.assemble(input, null);

		assertTrue(result.isEmpty());
	}

	@Test
	void assembleShapelessRejectsSecondarySingleChestEndpoints() {
		ItemStack chest = secondaryChest(singleChest());
		StorageTierUpgradeShapelessRecipe recipe = new StorageTierUpgradeShapelessRecipe(shapeless(chest));
		CraftingInput input = CraftingInput.of(1, 1, List.of(chest));

		ItemStack result = recipe.assemble(input, null);

		assertTrue(result.isEmpty());
	}

	@Test
	void assembleShapedRejectsSecondaryDoubleChestEndpoints() {
		ItemStack chest = secondaryChest(doubleChest());
		DoubleChestTierUpgradeRecipe recipe = new DoubleChestTierUpgradeRecipe(shaped(chest));
		CraftingInput input = CraftingInput.of(1, 1, List.of(chest));

		ItemStack result = recipe.assemble(input, null);

		assertTrue(result.isEmpty());
	}

	@Test
	void assembleShapelessRejectsSecondaryDoubleChestEndpoints() {
		ItemStack chest = secondaryChest(doubleChest());
		DoubleChestTierUpgradeShapelessRecipe recipe = new DoubleChestTierUpgradeShapelessRecipe(shapeless(chest));
		CraftingInput input = CraftingInput.of(1, 1, List.of(chest));

		ItemStack result = recipe.assemble(input, null);

		assertTrue(result.isEmpty());
	}

	@ParameterizedTest
	@MethodSource("tankUpgradeTargets")
	void assembleShapedTankUpgradePreservesCanonicalContentsAndComponents(TankBlockItem target) {
		RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
		ItemStack original = tankWithCanonicalContents();
		ItemStack originalSnapshot = original.copy();
		CraftingInput input = CraftingInput.of(1, 1, List.of(original));
		Ingredient ingredient = Ingredient.of(original.getItem());
		StorageTierUpgradeRecipe recipe = new StorageTierUpgradeRecipe(new ShapedRecipe("", CraftingBookCategory.MISC,
				new ShapedRecipePattern(1, 1, NonNullList.of(Ingredient.EMPTY, ingredient), Optional.empty()), new ItemStack(target)));
		assertTrue(recipe.matches(input, null));

		ItemStack result = recipe.assemble(input, registries);

		assertTankUpgradePreservesCanonicalContentsAndComponents(originalSnapshot, result, target);
		assertTrue(ItemStack.isSameItemSameComponents(originalSnapshot, original));
	}

	@ParameterizedTest
	@MethodSource("tankUpgradeTargets")
	void assembleShapelessTankUpgradePreservesCanonicalContentsAndComponents(TankBlockItem target) {
		RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
		ItemStack original = tankWithCanonicalContents();
		ItemStack originalSnapshot = original.copy();
		CraftingInput input = CraftingInput.of(1, 1, List.of(original));
		StorageTierUpgradeShapelessRecipe recipe = new StorageTierUpgradeShapelessRecipe(
				new ShapelessRecipe("", CraftingBookCategory.MISC, new ItemStack(target), NonNullList.of(Ingredient.EMPTY, Ingredient.of(original.getItem()))));
		assertTrue(recipe.matches(input, null));

		ItemStack result = recipe.assemble(input, registries);

		assertTankUpgradePreservesCanonicalContentsAndComponents(originalSnapshot, result, target);
		assertTrue(ItemStack.isSameItemSameComponents(originalSnapshot, original));
	}

	@ParameterizedTest
	@MethodSource("tankEligibilityCases")
	void matchesShapedTankRecipeOnlyWhenUnlinkedOrPrimary(String endpoint, ItemStack tank, boolean expected) {
		StorageTierUpgradeRecipe recipe = new StorageTierUpgradeRecipe(shaped(tank));
		CraftingInput input = CraftingInput.of(1, 1, List.of(tank));

		boolean matches = recipe.matches(input, null);

		assertEquals(expected, matches);
	}

	@ParameterizedTest
	@MethodSource("tankEligibilityCases")
	void matchesShapelessTankRecipeOnlyWhenUnlinkedOrPrimary(String endpoint, ItemStack tank, boolean expected) {
		StorageTierUpgradeShapelessRecipe recipe = new StorageTierUpgradeShapelessRecipe(shapeless(tank));
		CraftingInput input = CraftingInput.of(1, 1, List.of(tank));

		boolean matches = recipe.matches(input, null);

		assertEquals(expected, matches);
	}

	@Test
	void assembleShapedRejectsSecondaryTankEndpoints() {
		ItemStack tank = linkedTank(false);
		StorageTierUpgradeRecipe recipe = new StorageTierUpgradeRecipe(shaped(tank));
		CraftingInput input = CraftingInput.of(1, 1, List.of(tank));

		ItemStack result = recipe.assemble(input, null);

		assertTrue(result.isEmpty());
	}

	@Test
	void assembleShapelessRejectsSecondaryTankEndpoints() {
		ItemStack tank = linkedTank(false);
		StorageTierUpgradeShapelessRecipe recipe = new StorageTierUpgradeShapelessRecipe(shapeless(tank));
		CraftingInput input = CraftingInput.of(1, 1, List.of(tank));

		ItemStack result = recipe.assemble(input, null);

		assertTrue(result.isEmpty());
	}

	private static Stream<Arguments> tankEligibilityCases() {
		return Stream.of(Arguments.of("unlinked", new ItemStack(ModBlocks.DIAMOND_TANK_ITEM.get()), true), Arguments.of("primary", linkedTank(true), true),
				Arguments.of("secondary", linkedTank(false), false));
	}

	private static ItemStack linkedTank(boolean primary) {
		ItemStack tank = new ItemStack(ModBlocks.DIAMOND_TANK_ITEM.get());
		tank.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		tank.set(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT, primary);
		return tank;
	}

	private static Stream<TankBlockItem> tankUpgradeTargets() {
		return Stream.of(ModBlocks.COPPER_TANK_ITEM.get(), ModBlocks.IRON_TANK_ITEM.get(), ModBlocks.GOLD_TANK_ITEM.get(), ModBlocks.DIAMOND_TANK_ITEM.get(),
				ModBlocks.NETHERITE_TANK_ITEM.get());
	}

	private static ItemStack tankWithCanonicalContents() {
		ItemStack tank = new ItemStack(ModBlocks.TANK_ITEM.get());
		FluidStack fluid = new FluidStack(Fluids.WATER, 17000);
		fluid.set(DataComponents.CUSTOM_NAME, Component.literal("Component-bearing water"));
		tank.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(fluid));
		tank.set(ModDataComponents.TANK_UPGRADES, ItemContainerContents.fromItems(List.of(new ItemStack(ModItems.PUMP_UPGRADE.get()))));
		tank.set(ModDataComponents.LOCKED, true);
		tank.set(ModDataComponents.TANK_FLUID_MEMORY, SimpleFluidContent.copyOf(fluid.copyWithAmount(1)));
		tank.set(ModCoreDataComponents.STORAGE_UUID, UUID.randomUUID());
		tank.set(ModDataComponents.TANK_HEIGHT, 3);
		tank.set(DataComponents.CUSTOM_NAME, Component.literal("Stored fluid"));
		return tank;
	}

	private static void assertTankUpgradePreservesCanonicalContentsAndComponents(ItemStack original, ItemStack result, TankBlockItem target) {
		assertTrue(result.is(target));
		assertEquals(original.get(ModDataComponents.TANK_HEIGHT), result.get(ModDataComponents.TANK_HEIGHT));
		assertEquals(original.get(DataComponents.CUSTOM_NAME), result.get(DataComponents.CUSTOM_NAME));
		assertEquals(original.get(ModCoreDataComponents.STORAGE_UUID), result.get(ModCoreDataComponents.STORAGE_UUID));
		assertTrue(result.get(ModDataComponents.LOCKED));
		assertEquals(original.get(ModDataComponents.TANK_FLUID_MEMORY), result.get(ModDataComponents.TANK_FLUID_MEMORY));
		FluidStack fluid = original.get(ModCoreDataComponents.FLUID_CONTENTS).copy();
		FluidStack restoredFluid = result.get(ModCoreDataComponents.FLUID_CONTENTS).copy();
		assertTrue(FluidStack.isSameFluidSameComponents(fluid, restoredFluid));
		assertEquals(fluid.getAmount(), restoredFluid.getAmount());
		assertEquals(original.get(ModDataComponents.TANK_UPGRADES), result.get(ModDataComponents.TANK_UPGRADES));
		assertTrue(result.get(ModDataComponents.TANK_UPGRADES).getStackInSlot(0).is(ModItems.PUMP_UPGRADE));
		int slots = ((TankBlock) target.getBlock()).getTier().upgradeSlots();
		assertEquals(slots, result.get(ModCoreDataComponents.NUMBER_OF_UPGRADE_SLOTS));
	}

	private static Stream<Arguments> singleChestEligibilityCases() {
		return Stream.of(Arguments.of("unlinked", singleChest(), true), Arguments.of("secondary", secondaryChest(singleChest()), false),
				Arguments.of("primary", primaryChest(singleChest()), true));
	}

	private static Stream<Arguments> doubleChestEligibilityCases() {
		return Stream.of(Arguments.of("unlinked", doubleChest(), true), Arguments.of("secondary", secondaryChest(doubleChest()), false),
				Arguments.of("primary", primaryChest(doubleChest()), true));
	}

	private static ItemStack singleChest() {
		return new ItemStack(ModBlocks.DIAMOND_CHEST_ITEM.get());
	}

	private static ItemStack doubleChest() {
		ItemStack chest = singleChest();
		ChestBlockItem.setDoubleChest(chest, true);
		return chest;
	}

	private static ItemStack secondaryChest(ItemStack chest) {
		chest.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		return chest;
	}

	private static ItemStack primaryChest(ItemStack chest) {
		chest.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		chest.set(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT, true);
		return chest;
	}

	private static ShapedRecipe shaped(ItemStack storage) {
		return new ShapedRecipe("", CraftingBookCategory.MISC,
				new ShapedRecipePattern(1, 1, NonNullList.of(Ingredient.EMPTY, Ingredient.of(storage.getItem())), Optional.empty()),
				new ItemStack(ModBlocks.NETHERITE_CHEST_ITEM.get()));
	}

	private static ShapelessRecipe shapeless(ItemStack storage) {
		return new ShapelessRecipe("", CraftingBookCategory.MISC, new ItemStack(ModBlocks.NETHERITE_CHEST_ITEM.get()),
				NonNullList.of(Ingredient.EMPTY, Ingredient.of(storage.getItem())));
	}
}
