package net.p3pp3rf1y.sophisticatedstorage.crafting;

import net.minecraft.SharedConstants;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.items.ItemStackHandler;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageStackData;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageWrapper;
import net.p3pp3rf1y.sophisticatedstorage.block.TankBlock;
import net.p3pp3rf1y.sophisticatedstorage.block.TankItemContents;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import net.p3pp3rf1y.sophisticatedstorage.item.ChestBlockItem;
import net.p3pp3rf1y.sophisticatedstorage.item.TankBlockItem;
import net.p3pp3rf1y.sophisticatedstorage.settings.FluidMemorySettingsCategory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.UUID;
import java.util.function.Supplier;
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
		assertEquals(expected, new StorageTierUpgradeRecipe(shaped(chest)).matches(input(chest), null));
	}

	@ParameterizedTest
	@MethodSource("singleChestEligibilityCases")
	void matchesShapelessSingleChestRecipeOnlyWhenUnlinkedOrPrimary(String endpoint, ItemStack chest, boolean expected) {
		assertEquals(expected, new StorageTierUpgradeShapelessRecipe(shapeless(chest)).matches(input(chest), null));
	}

	@ParameterizedTest
	@MethodSource("doubleChestEligibilityCases")
	void matchesShapedDoubleChestRecipeOnlyWhenUnlinkedOrPrimary(String endpoint, ItemStack chest, boolean expected) {
		assertEquals(expected, new DoubleChestTierUpgradeRecipe(shaped(chest)).matches(input(chest), null));
	}

	@ParameterizedTest
	@MethodSource("doubleChestEligibilityCases")
	void matchesShapelessDoubleChestRecipeOnlyWhenUnlinkedOrPrimary(String endpoint, ItemStack chest, boolean expected) {
		assertEquals(expected, new DoubleChestTierUpgradeShapelessRecipe(shapeless(chest)).matches(input(chest), null));
	}

	@Test
	void assembleShapedRejectsSecondarySingleChestEndpoints() {
		ItemStack chest = link(singleChest(), false);
		assertTrue(new StorageTierUpgradeRecipe(shaped(chest)).assemble(input(chest), null).isEmpty());
	}

	@Test
	void assembleShapelessRejectsSecondarySingleChestEndpoints() {
		ItemStack chest = link(singleChest(), false);
		assertTrue(new StorageTierUpgradeShapelessRecipe(shapeless(chest)).assemble(input(chest), null).isEmpty());
	}

	@Test
	void assembleShapedRejectsSecondaryDoubleChestEndpoints() {
		ItemStack chest = link(doubleChest(), false);
		assertTrue(new DoubleChestTierUpgradeRecipe(shaped(chest)).assemble(input(chest), null).isEmpty());
	}

	@Test
	void assembleShapelessRejectsSecondaryDoubleChestEndpoints() {
		ItemStack chest = link(doubleChest(), false);
		assertTrue(new DoubleChestTierUpgradeShapelessRecipe(shapeless(chest)).assemble(input(chest), null).isEmpty());
	}

	@ParameterizedTest
	@MethodSource("tankUpgradeTargets")
	void assembleShapedTankUpgradePreservesCanonicalContentsAndComponents(TankBlockItem target) {
		ItemStack original = tankWithCanonicalContents();
		ItemStack snapshot = original.copy();
		CraftingContainer input = input(original);
		StorageTierUpgradeRecipe recipe = new StorageTierUpgradeRecipe(new ShapedRecipe(id(), "", CraftingBookCategory.MISC, 1, 1,
				NonNullList.of(Ingredient.EMPTY, Ingredient.of(original.getItem())), new ItemStack(target)));

		assertTrue(recipe.matches(input, null));
		ItemStack result = recipe.assemble(input, null);

		assertTankUpgradePreservesCanonicalContentsAndComponents(snapshot, result, target);
		assertTrue(ItemStack.isSameItemSameTags(snapshot, original));
	}

	@ParameterizedTest
	@MethodSource("tankUpgradeTargets")
	void assembleShapelessTankUpgradePreservesCanonicalContentsAndComponents(TankBlockItem target) {
		ItemStack original = tankWithCanonicalContents();
		ItemStack snapshot = original.copy();
		CraftingContainer input = input(original);
		StorageTierUpgradeShapelessRecipe recipe = new StorageTierUpgradeShapelessRecipe(new ShapelessRecipe(id(), "", CraftingBookCategory.MISC,
				new ItemStack(target), NonNullList.of(Ingredient.EMPTY, Ingredient.of(original.getItem()))));

		assertTrue(recipe.matches(input, null));
		ItemStack result = recipe.assemble(input, null);

		assertTankUpgradePreservesCanonicalContentsAndComponents(snapshot, result, target);
		assertTrue(ItemStack.isSameItemSameTags(snapshot, original));
	}

	@ParameterizedTest
	@MethodSource("tankEligibilityCases")
	void matchesShapedTankRecipeOnlyWhenUnlinkedOrPrimary(String endpoint, ItemStack tank, boolean expected) {
		assertEquals(expected, new StorageTierUpgradeRecipe(shaped(tank)).matches(input(tank), null));
	}

	@ParameterizedTest
	@MethodSource("tankEligibilityCases")
	void matchesShapelessTankRecipeOnlyWhenUnlinkedOrPrimary(String endpoint, ItemStack tank, boolean expected) {
		assertEquals(expected, new StorageTierUpgradeShapelessRecipe(shapeless(tank)).matches(input(tank), null));
	}

	@Test
	void assembleShapedRejectsSecondaryTankEndpoints() {
		ItemStack tank = link(new ItemStack(ModBlocks.DIAMOND_TANK_ITEM.get()), false);
		assertTrue(new StorageTierUpgradeRecipe(shaped(tank)).assemble(input(tank), null).isEmpty());
	}

	@Test
	void assembleShapelessRejectsSecondaryTankEndpoints() {
		ItemStack tank = link(new ItemStack(ModBlocks.DIAMOND_TANK_ITEM.get()), false);
		assertTrue(new StorageTierUpgradeShapelessRecipe(shapeless(tank)).assemble(input(tank), null).isEmpty());
	}

	private static Stream<Arguments> tankEligibilityCases() {
		return eligibilityCases(() -> new ItemStack(ModBlocks.DIAMOND_TANK_ITEM.get()));
	}

	private static Stream<TankBlockItem> tankUpgradeTargets() {
		return Stream.of(ModBlocks.COPPER_TANK_ITEM.get(), ModBlocks.IRON_TANK_ITEM.get(), ModBlocks.GOLD_TANK_ITEM.get(), ModBlocks.DIAMOND_TANK_ITEM.get(),
				ModBlocks.NETHERITE_TANK_ITEM.get()).map(item -> (TankBlockItem) item);
	}

	private static ItemStack tankWithCanonicalContents() {
		ItemStack tank = new ItemStack(ModBlocks.TANK_ITEM.get());
		FluidStack fluid = new FluidStack(Fluids.WATER, 17000);
		CompoundTag identity = new CompoundTag();
		identity.putString("identity", "Component-bearing water");
		fluid.setTag(identity);
		tank.getOrCreateTag().put("fluidContents", fluid.writeToNBT(new CompoundTag()));
		ItemStackHandler upgrades = new ItemStackHandler(3);
		upgrades.setStackInSlot(2, new ItemStack(ModItems.PUMP_UPGRADE.get()));
		tank.getTag().put("tankUpgrades", upgrades.serializeNBT());
		ItemStackHandler containers = new ItemStackHandler(4);
		containers.setStackInSlot(3, new ItemStack(Items.BUCKET, 2));
		tank.getTag().put("tankContainers", containers.serializeNBT());
		TankItemContents.setFlag(tank, "locked", true);
		tank.getTag().put("tankFluidMemory", FluidMemorySettingsCategory.writeIdentity(fluid));
		tank.getTag().putUUID(StorageWrapper.UUID_TAG, UUID.randomUUID());
		TankItemContents.height(tank, 3);
		tank.setHoverName(Component.literal("Stored fluid"));
		return tank;
	}

	private static void assertTankUpgradePreservesCanonicalContentsAndComponents(ItemStack original, ItemStack result, TankBlockItem target) {
		assertTrue(result.is(target));
		assertEquals(TankItemContents.height(original), TankItemContents.height(result));
		assertEquals(original.getHoverName(), result.getHoverName());
		assertEquals(original.getTag().getUUID(StorageWrapper.UUID_TAG), result.getTag().getUUID(StorageWrapper.UUID_TAG));
		assertTrue(TankItemContents.flag(result, "locked", false));
		assertEquals(original.getTag().getCompound("tankFluidMemory"), result.getTag().getCompound("tankFluidMemory"));
		FluidStack fluid = FluidStack.loadFluidStackFromNBT(original.getTag().getCompound("fluidContents"));
		FluidStack restored = FluidStack.loadFluidStackFromNBT(result.getTag().getCompound("fluidContents"));
		assertTrue(fluid.isFluidEqual(restored));
		assertEquals(fluid.getAmount(), restored.getAmount());
		assertEquals(fluid.getTag(), restored.getTag());
		assertEquals(original.getTag().getCompound("tankUpgrades"), result.getTag().getCompound("tankUpgrades"));
		assertEquals(original.getTag().getCompound("tankContainers"), result.getTag().getCompound("tankContainers"));
		assertTrue(TankItemContents.hasContents(result));
		int slots = ((TankBlock) target.getBlock()).getTier().upgradeSlots();
		assertEquals(slots, result.getTag().getInt(StorageWrapper.NUMBER_OF_UPGRADE_SLOTS_TAG));
	}

	private static Stream<Arguments> singleChestEligibilityCases() {
		return eligibilityCases(StorageTierUpgradeRecipeTest::singleChest);
	}

	private static Stream<Arguments> doubleChestEligibilityCases() {
		return eligibilityCases(StorageTierUpgradeRecipeTest::doubleChest);
	}

	private static Stream<Arguments> eligibilityCases(Supplier<ItemStack> item) {
		return Stream.of(Arguments.of("unlinked", item.get(), true), Arguments.of("primary", link(item.get(), true), true),
				Arguments.of("secondary", link(item.get(), false), false));
	}

	private static ItemStack singleChest() {
		return new ItemStack(ModBlocks.DIAMOND_CHEST_ITEM.get());
	}

	private static ItemStack doubleChest() {
		ItemStack chest = singleChest();
		ChestBlockItem.setDoubleChest(chest, true);
		return chest;
	}

	private static ItemStack link(ItemStack storage, boolean primary) {
		LinkedStorageStackData.setEndpoint(storage, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		LinkedStorageStackData.setPrimaryEndpoint(storage, primary);
		return storage;
	}

	private static CraftingContainer input(ItemStack storage) {
		return new TransientCraftingContainer(null, 1, 1, NonNullList.of(ItemStack.EMPTY, storage));
	}

	private static ResourceLocation id() {
		return new ResourceLocation("test", "tank_upgrade");
	}

	private static ShapedRecipe shaped(ItemStack storage) {
		return new ShapedRecipe(id(), "", CraftingBookCategory.MISC, 1, 1, NonNullList.of(Ingredient.EMPTY, Ingredient.of(storage.getItem())),
				new ItemStack(ModBlocks.NETHERITE_CHEST_ITEM.get()));
	}

	private static ShapelessRecipe shapeless(ItemStack storage) {
		return new ShapelessRecipe(id(), "", CraftingBookCategory.MISC, new ItemStack(ModBlocks.NETHERITE_CHEST_ITEM.get()),
				NonNullList.of(Ingredient.EMPTY, Ingredient.of(storage.getItem())));
	}
}
