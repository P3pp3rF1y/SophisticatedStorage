package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import net.p3pp3rf1y.sophisticatedstorage.item.TankBlockItem;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TankItemContentsTest {
	private RegistryAccess registries;
	private MockedStatic<RegistryHelper> registryMock;

	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageLinkedCapabilitiesTest.bootstrapMinecraft();
	}

	@AfterAll
	static void clearConfig() {
		StorageLinkedCapabilitiesTest.clearConfig();
	}

	@BeforeEach
	void mockRegistryAccess() {
		registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
		registryMock = mockStatic(RegistryHelper.class, CALLS_REAL_METHODS);
		registryMock.when(RegistryHelper::getRegistryAccess).thenReturn(Optional.of(registries));
	}

	@AfterEach
	void closeRegistryMock() {
		registryMock.close();
	}

	@Test
	void readAndWritePreserveOverCapacityFluidAndSparseInventorySlots() {
		ItemStack original = portableTank();
		CompoundTag canonical = TankItemContents.read(original, registries);
		ItemStack restored = original.copy();
		TankItemContents.clearContents(restored);

		TankItemContents.write(restored, canonical, registries);

		assertPortableContents(restored);
		assertEquals(original.get(ModCoreDataComponents.STORAGE_UUID), restored.get(ModCoreDataComponents.STORAGE_UUID));
		assertEquals(original.get(ModDataComponents.TANK_UPGRADES), restored.get(ModDataComponents.TANK_UPGRADES));
		assertEquals(original.get(ModDataComponents.TANK_CONTAINERS), restored.get(ModDataComponents.TANK_CONTAINERS));
	}

	@Test
	void drainOnAnItemCopyDoesNotChangeTheOriginalFluid() {
		ItemStack original = portableTank();
		ItemStack unchanged = original.copy();
		ItemStack copy = original.copy();
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(copy);

		wrapper.getTankFluidHandler().drain(1000, FluidAction.EXECUTE);

		assertTrue(ItemStack.isSameItemSameComponents(unchanged, original));
		assertEquals(199000, copy.get(ModCoreDataComponents.FLUID_CONTENTS).getAmount());
		assertPortableContents(original);
	}

	@Test
	void removingAnUpgradeFromAnItemCopyDoesNotChangeTheOriginalUpgrades() {
		ItemStack original = portableTank();
		ItemStack unchanged = original.copy();
		ItemStack copy = original.copy();
		copy.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(copy.get(ModCoreDataComponents.FLUID_CONTENTS).copy().copyWithAmount(1000)));
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(copy);

		wrapper.getUpgradeHandler().setStackInSlot(2, ItemStack.EMPTY);

		assertTrue(ItemStack.isSameItemSameComponents(unchanged, original));
		assertFalse(copy.has(ModDataComponents.TANK_UPGRADES));
		assertPortableContents(original);
	}

	@Test
	void removingAContainerFromAnItemCopyDoesNotChangeTheOriginalContainers() {
		ItemStack original = portableTank();
		ItemStack unchanged = original.copy();
		ItemStack copy = original.copy();
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(copy);

		wrapper.getContainerInventory().setStackInSlot(3, ItemStack.EMPTY);

		assertTrue(ItemStack.isSameItemSameComponents(unchanged, original));
		assertEquals(2, copy.get(ModDataComponents.TANK_CONTAINERS).getSlots());
		assertPortableContents(original);
	}

	@Test
	void clearContentsRemovesOnlyCanonicalContentsAndRetainsPortableMetadata() {
		ItemStack stack = portableTank();
		ItemStack expected = stack.copy();
		expected.remove(ModCoreDataComponents.FLUID_CONTENTS);
		expected.remove(ModDataComponents.TANK_UPGRADES);
		expected.remove(ModDataComponents.TANK_CONTAINERS);

		TankItemContents.clearContents(stack);

		assertFalse(TankItemContents.hasContents(stack));
		assertTrue(TankItemContents.hasPortableData(stack));
		assertTrue(ItemStack.isSameItemSameComponents(expected, stack));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void snapshotContentsRestoresEmptyRememberedTankSettings(boolean packed) {
		FluidStack water = rememberedWater();
		TankItemStorageWrapper moving = emptyMovingTankRemembering(water, packed);
		ItemStack source = moving.getWrappedStorageStack();
		ItemStack original = source.copy();

		ItemStack snapshot = MovingTankContents.snapshotContents(source.copy(), moving, registries);
		TankItemStorageWrapper restored = new TankItemStorageWrapper(snapshot);
		TankFluidHandler handler = restored.getTankFluidHandler();
		boolean restoredEmpty = handler.getFluidInTank(0).isEmpty();
		assertTrue(restoredEmpty);
		assertTrue(snapshot.getOrDefault(ModDataComponents.LOCKED, false));
		assertTrue(snapshot.getOrDefault(ModDataComponents.TANK_FLUID_MEMORY, SimpleFluidContent.EMPTY).isSameFluidSameComponents(water));
		assertTrue(ItemStack.isSameItemSameComponents(original, source));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void fillRejectsDifferentComponentsAfterSnapshotRestore(boolean packed) {
		TankItemStorageWrapper moving = emptyMovingTankRemembering(rememberedWater(), packed);
		ItemStack snapshot = MovingTankContents.snapshotContents(moving.getWrappedStorageStack().copy(), moving, registries);
		TankFluidHandler handler = new TankItemStorageWrapper(snapshot).getTankFluidHandler();

		int rejected = handler.fill(new FluidStack(Fluids.WATER, 100), FluidAction.EXECUTE);

		assertEquals(0, rejected);
		assertTrue(handler.getFluidInTank(0).isEmpty());
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void fillSimulatesMatchingComponentsAfterSnapshotRestore(boolean packed) {
		FluidStack water = rememberedWater();
		TankItemStorageWrapper moving = emptyMovingTankRemembering(water, packed);
		ItemStack snapshot = MovingTankContents.snapshotContents(moving.getWrappedStorageStack().copy(), moving, registries);
		TankFluidHandler handler = new TankItemStorageWrapper(snapshot).getTankFluidHandler();

		int accepted = handler.fill(water.copyWithAmount(100), FluidAction.SIMULATE);

		assertEquals(100, accepted);
		assertTrue(handler.getFluidInTank(0).isEmpty());
	}

	@Test
	void prepareDropPreservesTheEmptyPackedTanksLockMemory() {
		FluidStack water = rememberedWater();
		TankItemStorageWrapper moving = emptyMovingTankRemembering(water, true);
		ItemStack snapshot = MovingTankContents.snapshotContents(moving.getWrappedStorageStack().copy(), moving, registries);
		ItemStack drop = snapshot.copy();

		TankItemContents.prepareDrop(drop);

		assertTrue(drop.getOrDefault(ModDataComponents.LOCKED, false));
		assertTrue(drop.getOrDefault(ModDataComponents.TANK_FLUID_MEMORY, SimpleFluidContent.EMPTY).isSameFluidSameComponents(water));
		assertTrue(ItemStack.isSameItemSameComponents(snapshot, drop));
	}

	@Test
	void prepareDropClearsLockMemoryOnlyOnTheUnpackedDropCopy() {
		TankItemStorageWrapper moving = emptyMovingTankRemembering(rememberedWater(), false);
		moving.getWrappedStorageStack().set(DataComponents.CUSTOM_NAME, Component.literal("Moving tank"));
		ItemStack snapshot = MovingTankContents.snapshotContents(moving.getWrappedStorageStack().copy(), moving, registries);
		ItemStack original = snapshot.copy();
		ItemStack drop = snapshot.copy();
		ItemStack expected = snapshot.copy();
		expected.remove(ModDataComponents.LOCKED);
		expected.remove(ModDataComponents.TANK_FLUID_MEMORY);

		TankItemContents.prepareDrop(drop);

		assertFalse(drop.has(ModDataComponents.LOCKED));
		assertFalse(drop.has(ModDataComponents.TANK_FLUID_MEMORY));
		assertEquals(Component.literal("Moving tank"), drop.get(DataComponents.CUSTOM_NAME));
		assertTrue(ItemStack.isSameItemSameComponents(expected, drop));
		assertEquals(expected.getCount(), drop.getCount());
		assertTrue(snapshot.getOrDefault(ModDataComponents.LOCKED, false));
		assertTrue(snapshot.has(ModDataComponents.TANK_FLUID_MEMORY));
		assertTrue(ItemStack.isSameItemSameComponents(original, snapshot));
	}

	private static TankItemStorageWrapper emptyMovingTankRemembering(FluidStack water, boolean packed) {
		ItemStack original = new ItemStack(ModBlocks.TANK_ITEM.get());
		TankItemStorageWrapper moving = new TankItemStorageWrapper(original);
		moving.getTankFluidHandler().fill(water, FluidAction.EXECUTE);
		original.set(ModDataComponents.LOCKED, true);
		moving.updateFluidLock(true);
		moving.getTankFluidHandler().drain(water.getAmount(), FluidAction.EXECUTE);
		original.set(ModDataComponents.PACKED, packed);
		return moving;
	}

	private static FluidStack rememberedWater() {
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		water.set(DataComponents.CUSTOM_NAME, Component.literal("Distinct fluid"));
		return water;
	}

	private static ItemStack portableTank() {
		ItemStack stack = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
		FluidStack fluid = new FluidStack(Fluids.WATER, 200000);
		fluid.set(DataComponents.CUSTOM_NAME, Component.literal("Distinct fluid"));
		ItemStack upgrade = new ItemStack(ModItems.PUMP_UPGRADE.get());
		upgrade.set(DataComponents.CUSTOM_NAME, Component.literal("Configured pump"));
		ItemStack input = new ItemStack(Items.BUCKET, 4);
		ItemStack output = new ItemStack(Items.WATER_BUCKET);
		output.set(DataComponents.CUSTOM_NAME, Component.literal("Container result"));
		stack.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(fluid));
		stack.set(ModCoreDataComponents.NUMBER_OF_UPGRADE_SLOTS, 3);
		stack.set(ModDataComponents.TANK_UPGRADES, ItemContainerContents.fromItems(List.of(ItemStack.EMPTY, ItemStack.EMPTY, upgrade)));
		stack.set(ModDataComponents.TANK_CONTAINERS, ItemContainerContents.fromItems(List.of(ItemStack.EMPTY, input, ItemStack.EMPTY, output)));
		stack.set(ModCoreDataComponents.STORAGE_UUID, UUID.randomUUID());
		stack.set(ModDataComponents.TANK_HEIGHT, 3);
		stack.set(ModDataComponents.PACKED, true);
		stack.set(ModDataComponents.LOCKED, true);
		stack.set(ModDataComponents.LOCK_VISIBLE, false);
		stack.set(ModDataComponents.SHOWS_TIER, false);
		stack.set(ModDataComponents.UPGRADES_VISIBLE, false);
		stack.set(ModDataComponents.TANK_ITEM_MODE, TankBlockItem.Mode.DISPENSE_FLUID);
		stack.set(DataComponents.CUSTOM_NAME, Component.literal("Portable tank"));
		return stack;
	}

	private static void assertPortableContents(ItemStack stack) {
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(stack);
		FluidStack fluid = wrapper.getTankFluidHandler().getFluidInTank(0);
		assertEquals(200000, fluid.getAmount());
		assertEquals(Component.literal("Distinct fluid"), fluid.get(DataComponents.CUSTOM_NAME));
		assertEquals(96000, wrapper.getCapacity());
		assertTrue(wrapper.getUpgradeHandler().getStackInSlot(0).isEmpty());
		assertTrue(wrapper.getUpgradeHandler().getStackInSlot(1).isEmpty());
		assertEquals(Component.literal("Configured pump"), wrapper.getUpgradeHandler().getStackInSlot(2).get(DataComponents.CUSTOM_NAME));
		assertTrue(wrapper.getContainerInventory().getStackInSlot(0).isEmpty());
		assertEquals(4, wrapper.getContainerInventory().getStackInSlot(1).getCount());
		assertTrue(wrapper.getContainerInventory().getStackInSlot(2).isEmpty());
		assertEquals(Component.literal("Container result"), wrapper.getContainerInventory().getStackInSlot(3).get(DataComponents.CUSTOM_NAME));
	}
}
