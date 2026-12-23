package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidActionResult;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.api.StorageContentsType;
import net.p3pp3rf1y.sophisticatedcore.controller.IControllableStorage;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.upgrades.IUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.magnet.MagnetUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.upgrades.magnet.MagnetUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedcore.upgrades.voiding.VoidType;
import net.p3pp3rf1y.sophisticatedcore.upgrades.voiding.VoidUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.upgrades.voiding.VoidUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedcore.upgrades.xppump.XpPumpUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.upgrades.xppump.XpPumpUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TankStorageWrapperTest {
	private MockedStatic<RegistryHelper> registryMock;
	private Map<TankTier, Integer> previousCapacities;
	private Map<TankTier, Integer> previousUpgradeSlots;

	@BeforeEach
	void initializeRegistryAndRememberCapacityConfiguration() {
		registryMock = registry();
		previousCapacities = new HashMap<>();
		previousUpgradeSlots = new HashMap<>();
		for (TankTier tier : TankTier.values()) {
			previousCapacities.put(tier, tankConfig(tier).capacity.get());
			previousUpgradeSlots.put(tier, tankConfig(tier).upgradeSlotCount.get());
		}
	}

	@AfterEach
	void restoreCapacityConfigurationAndCloseRegistry() {
		previousCapacities.forEach((tier, value) -> tankConfig(tier).capacity.set(value));
		previousUpgradeSlots.forEach((tier, value) -> tankConfig(tier).upgradeSlotCount.set(value));
		registryMock.close();
	}
	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageLinkedCapabilitiesTest.bootstrapMinecraft();
	}

	@AfterAll
	static void clearConfig() {
		StorageLinkedCapabilitiesTest.clearConfig();
	}

	@Test
	void insertItemRejectsForbiddenUpgrades() {
		TankStorageWrapper wrapper = wrapper(TankTier.IRON, 2, new AtomicBoolean());
		ItemStack forbidden = new ItemStack(ModItems.HOPPER_UPGRADE.get());

		ItemStack rejected = wrapper.getUpgradeHandler().insertItem(1, forbidden, false);

		assertTrue(ItemStack.isSameItemSameComponents(forbidden, rejected));
		assertTrue(wrapper.getUpgradeHandler().getStackInSlot(1).isEmpty());
	}

	@Test
	void setStackInSlotRejectsForbiddenUpgrades() {
		TankStorageWrapper wrapper = wrapper(TankTier.IRON, 2, new AtomicBoolean());
		ItemStack forbidden = new ItemStack(ModItems.HOPPER_UPGRADE.get());

		assertThrows(IllegalArgumentException.class, () -> wrapper.getUpgradeHandler().setStackInSlot(1, forbidden));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void extractItemRejectsRemovalWhenFluidWouldExceedRemainingCapacity(boolean simulate) {
		TankStorageWrapper wrapper = upgradedWrapper(TankTier.IRON, 2);
		wrapper.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 48000), IFluidHandler.FluidAction.EXECUTE);

		ItemStack removed = wrapper.getUpgradeHandler().extractItem(0, 1, simulate);

		assertTrue(removed.isEmpty());
		assertTrue(wrapper.getUpgradeHandler().getStackInSlot(0).is(ModItems.STACK_UPGRADE_TIER_1));
		assertEquals(64000, wrapper.getCapacity());
		assertEquals(48000, wrapper.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@ParameterizedTest
	@MethodSource("capacityReducingReplacements")
	void setStackInSlotRejectsCapacityReducingReplacements(ItemStack replacement) {
		TankStorageWrapper wrapper = upgradedWrapper(TankTier.IRON, 2);
		wrapper.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 48000), IFluidHandler.FluidAction.EXECUTE);

		assertThrows(IllegalArgumentException.class, () -> wrapper.getUpgradeHandler().setStackInSlot(0, replacement));
		assertTrue(wrapper.getUpgradeHandler().getStackInSlot(0).is(ModItems.STACK_UPGRADE_TIER_1));
	}

	private static Stream<ItemStack> capacityReducingReplacements() {
		return Stream.of(ItemStack.EMPTY, new ItemStack(ModItems.STACK_DOWNGRADE_TIER_1.get()));
	}

	@Test
	void extractItemAllowsCapacityUpgradeRemovalAfterEnoughFluidWasDrained() {
		TankStorageWrapper wrapper = upgradedWrapper(TankTier.IRON, 2);
		wrapper.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 48000), IFluidHandler.FluidAction.EXECUTE);
		wrapper.getTankFluidHandler().drain(16000, IFluidHandler.FluidAction.EXECUTE);

		ItemStack removed = wrapper.getUpgradeHandler().extractItem(0, 1, false);

		assertTrue(removed.is(ModItems.STACK_UPGRADE_TIER_1));
		assertEquals(32000, wrapper.getCapacity());
		assertEquals(32000, wrapper.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@ParameterizedTest
	@EnumSource(TankTier.class)
	void getCapacityScalesEachTierConfiguredCapacityByHeightAndUpgrade(TankTier tier) {
		tankConfig(tier).capacity.set(12_345);
		TankStorageWrapper wrapper = upgradedWrapper(tier, 3);

		int capacity = wrapper.getCapacity();

		assertEquals(74_070, capacity);
		assertEquals(capacity, wrapper.getTankFluidHandler().getTankCapacity(0));
	}

	@ParameterizedTest
	@EnumSource(TankTier.class)
	void loadCanonicalDataRetainsOverCapacityFluidAfterConfiguredCapacityReduction(TankTier tier) {
		tankConfig(tier).capacity.set(16_000);
		TankStorageWrapper original = upgradedWrapper(tier, 3);
		int amount = original.getCapacity() / 2;
		original.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, amount), IFluidHandler.FluidAction.EXECUTE);
		CompoundTag data = original.saveCanonicalData(new CompoundTag());
		tankConfig(tier).capacity.set(1000);
		TankStorageWrapper restored = wrapper(tier, 3, new AtomicBoolean());

		restored.loadCanonicalData(data);

		assertEquals(original.getCapacity(), restored.getCapacity());
		assertTrue(restored.getCapacity() < amount);
		assertEquals(amount, restored.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@ParameterizedTest
	@EnumSource(TankTier.class)
	void fillRejectsAdditionalFluidAfterConfiguredCapacityReduction(TankTier tier) {
		tankConfig(tier).capacity.set(16_000);
		TankStorageWrapper wrapper = upgradedWrapper(tier, 3);
		int amount = wrapper.getCapacity() / 2;
		wrapper.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, amount), IFluidHandler.FluidAction.EXECUTE);
		tankConfig(tier).capacity.set(1000);

		int filled = wrapper.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertEquals(amount, wrapper.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@ParameterizedTest
	@EnumSource(TankTier.class)
	void getCapacityClampsConfiguredCapacityOverflowToIntegerMaximum(TankTier tier) {
		tankConfig(tier).capacity.set(Integer.MAX_VALUE);
		TankStorageWrapper wrapper = upgradedWrapper(tier, 3);

		int capacity = wrapper.getCapacity();

		assertEquals(Integer.MAX_VALUE, capacity);
	}

	@Test
	void loadCanonicalDataRestoresFluidAndCapacityUpgradesWithoutItemSlots() {
		TankStorageWrapper original = wrapper(TankTier.DIAMOND, 5, new AtomicBoolean());
		original.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.STACK_UPGRADE_TIER_2.get()));
		original.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 200000), IFluidHandler.FluidAction.EXECUTE);
		CompoundTag saved = original.saveCanonicalData(new CompoundTag());
		TankStorageWrapper restored = wrapper(TankTier.DIAMOND, 5, new AtomicBoolean());

		restored.loadCanonicalData(saved.copy());

		assertEquals(1280000, restored.getCapacity());
		assertEquals(200000, restored.getTankFluidHandler().getFluidInTank(0).getAmount());
		assertTrue(restored.getUpgradeHandler().getStackInSlot(0).is(ModItems.STACK_UPGRADE_TIER_2));
		assertEquals(0, restored.getInventoryHandler().getSlots());
	}

	@ParameterizedTest
	@MethodSource("restoredFillCases")
	void fillUsesTheLiveLockAfterCanonicalContentsAreRestored(FluidStack incoming, int expectedFilled, int expectedContents) {
		AtomicBoolean locked = new AtomicBoolean();
		TankStorageWrapper original = wrapper(TankTier.DIAMOND, 5, locked);
		original.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 200000), IFluidHandler.FluidAction.EXECUTE);
		TankStorageWrapper restored = wrapper(TankTier.DIAMOND, 5, locked);
		restored.loadCanonicalData(original.saveCanonicalData(new CompoundTag()));
		locked.set(true);

		int filled = restored.getTankFluidHandler().fill(incoming, IFluidHandler.FluidAction.EXECUTE);

		assertEquals(expectedFilled, filled);
		assertEquals(expectedContents, restored.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	private static Stream<Arguments> restoredFillCases() {
		return Stream.of(Arguments.of(new FluidStack(Fluids.WATER, 1000), 1000, 201000), Arguments.of(new FluidStack(Fluids.LAVA, 1000), 0, 200000));
	}

	@ParameterizedTest
	@EnumSource(TankTier.class)
	void loadCanonicalDataPreservesUpgradesInAdditionalConfiguredSlots(TankTier tier) {
		tankConfig(tier).upgradeSlotCount.set(7);
		TankStorageWrapper original = wrapper(tier, 1, new AtomicBoolean());
		original.getUpgradeHandler().setStackInSlot(6, new ItemStack(ModItems.PUMP_UPGRADE.get()));
		original.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		CompoundTag saved = original.saveCanonicalData(new CompoundTag());
		TankStorageWrapper restored = wrapper(tier, 1, new AtomicBoolean());

		restored.loadCanonicalData(saved);

		assertEquals(7, restored.getUpgradeHandler().getSlots());
		assertTrue(restored.getUpgradeHandler().getStackInSlot(6).is(ModItems.PUMP_UPGRADE.get()));
		assertEquals(1000, restored.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@ParameterizedTest
	@EnumSource(TankTier.class)
	void partitionContentsKeepsUpgradesBeyondTheDefaultTierSlots(TankTier tier) {
		tankConfig(tier).upgradeSlotCount.set(7);
		TankStorageWrapper original = wrapper(tier, 1, new AtomicBoolean());
		List<ItemStack> upgrades = new ArrayList<>();
		for (int slot = 0; slot < 6; slot++) {
			upgrades.add(ItemStack.EMPTY);
		}
		upgrades.add(new ItemStack(ModItems.PUMP_UPGRADE.get()));

		CompoundTag partition = original.partitionContents(new FluidStack(Fluids.WATER, 1000), upgrades, false);
		TankStorageWrapper restored = wrapper(tier, 1, new AtomicBoolean());
		restored.loadCanonicalData(partition);

		assertEquals(7, restored.getUpgradeHandler().getSlots());
		assertTrue(restored.getUpgradeHandler().getStackInSlot(6).is(ModItems.PUMP_UPGRADE.get()));
		assertEquals(1000, restored.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getCapacityDoesNotUseAnotherTierConfiguredCapacity() {
		TankStorageWrapper iron = wrapper(TankTier.IRON, 2, new AtomicBoolean());
		int originalCapacity = iron.getCapacity();
		Config.SERVER.woodTank.capacity.set(123);
		Config.SERVER.goldTank.capacity.set(456);

		int capacity = iron.getCapacity();

		assertEquals(originalCapacity, capacity);
	}

	@Test
	void fillItemCapabilityStoresFluidWhenExecuted() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);

		int filled = capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);

		assertEquals(1000, filled);
		assertSame(stack, capability.getContainer());
		assertEquals(1000, capability.getFluidInTank(0).getAmount());
	}

	@Test
	void fillItemCapabilityLeavesComponentsUnchangedWhenSimulated() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		ItemStack original = stack.copy();
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);

		int filled = capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.SIMULATE);

		assertEquals(1000, filled);
		assertSame(stack, capability.getContainer());
		assertTrue(capability.getFluidInTank(0).isEmpty());
		assertTrue(ItemStack.isSameItemSameComponents(original, stack));
	}

	@Test
	void fillItemCapabilityReadsExternallyReplacedComponents() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		stack.remove(ModCoreDataComponents.FLUID_CONTENTS);

		int filled = capability.fill(new FluidStack(Fluids.LAVA, 500), IFluidHandler.FluidAction.EXECUTE);

		assertEquals(500, filled);
		assertTrue(capability.getFluidInTank(0).is(Fluids.LAVA));
		assertEquals(500, capability.getFluidInTank(0).getAmount());
	}

	@Test
	void drainItemCapabilitySimulationLeavesComponentsUnchanged() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		capability.fill(new FluidStack(Fluids.LAVA, 500), IFluidHandler.FluidAction.EXECUTE);
		ItemStack original = stack.copy();

		FluidStack drained = capability.drain(1000, IFluidHandler.FluidAction.SIMULATE);

		assertEquals(500, drained.getAmount());
		assertTrue(ItemStack.isSameItemSameComponents(original, stack));
	}

	@Test
	void getCapabilityRetainedHandlerReportsUnavailableTankViewsForStackedItems() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		capability.fill(water, IFluidHandler.FluidAction.EXECUTE);
		stack.setCount(2);
		ItemStack unavailable = stack.copy();

		ItemStack container = capability.getContainer();
		int tanks = capability.getTanks();
		int capacity = capability.getTankCapacity(0);
		FluidStack fluid = capability.getFluidInTank(0);
		boolean valid = capability.isFluidValid(0, water);

		assertSame(stack, container);
		assertEquals(0, tanks);
		assertEquals(0, capacity);
		assertTrue(fluid.isEmpty());
		assertFalse(valid);
		assertTrue(ItemStack.isSameItemSameComponents(unavailable, stack));
		assertEquals(2, stack.getCount());
	}

	@Test
	void getCapabilityRetainedHandlerReportsUnavailableTankViewsForMissingLinkedHost() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		capability.fill(water, IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		ItemStack unavailable = stack.copy();

		ItemStack container = capability.getContainer();
		int tanks = capability.getTanks();
		int capacity = capability.getTankCapacity(0);
		FluidStack fluid = capability.getFluidInTank(0);
		boolean valid = capability.isFluidValid(0, water);

		assertSame(stack, container);
		assertEquals(0, tanks);
		assertEquals(0, capacity);
		assertTrue(fluid.isEmpty());
		assertFalse(valid);
		assertTrue(ItemStack.isSameItemSameComponents(unavailable, stack));
		assertEquals(1, stack.getCount());
	}

	@Test
	void fillRetainedItemCapabilityRejectsStackedItems() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		capability.fill(water, IFluidHandler.FluidAction.EXECUTE);
		stack.setCount(2);
		ItemStack unavailable = stack.copy();

		int filled = capability.fill(water, IFluidHandler.FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertTrue(ItemStack.isSameItemSameComponents(unavailable, stack));
		assertEquals(2, stack.getCount());
	}

	@Test
	void fillRetainedItemCapabilityRejectsMissingLinkedHost() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		capability.fill(water, IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		ItemStack unavailable = stack.copy();

		int filled = capability.fill(water, IFluidHandler.FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertTrue(ItemStack.isSameItemSameComponents(unavailable, stack));
		assertEquals(1, stack.getCount());
	}

	@Test
	void drainRetainedItemCapabilityByAmountRejectsStackedItems() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		stack.setCount(2);
		ItemStack unavailable = stack.copy();

		FluidStack drained = capability.drain(1000, IFluidHandler.FluidAction.EXECUTE);

		assertTrue(drained.isEmpty());
		assertTrue(ItemStack.isSameItemSameComponents(unavailable, stack));
		assertEquals(2, stack.getCount());
	}

	@Test
	void drainRetainedItemCapabilityByResourceRejectsStackedItems() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		capability.fill(water, IFluidHandler.FluidAction.EXECUTE);
		stack.setCount(2);
		ItemStack unavailable = stack.copy();

		FluidStack drained = capability.drain(water, IFluidHandler.FluidAction.EXECUTE);

		assertTrue(drained.isEmpty());
		assertTrue(ItemStack.isSameItemSameComponents(unavailable, stack));
		assertEquals(2, stack.getCount());
	}

	@Test
	void drainRetainedItemCapabilityByAmountRejectsMissingLinkedHost() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		ItemStack unavailable = stack.copy();

		FluidStack drained = capability.drain(1000, IFluidHandler.FluidAction.EXECUTE);

		assertTrue(drained.isEmpty());
		assertTrue(ItemStack.isSameItemSameComponents(unavailable, stack));
		assertEquals(1, stack.getCount());
	}

	@Test
	void drainRetainedItemCapabilityByResourceRejectsMissingLinkedHost() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		capability.fill(water, IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		ItemStack unavailable = stack.copy();

		FluidStack drained = capability.drain(water, IFluidHandler.FluidAction.EXECUTE);

		assertTrue(drained.isEmpty());
		assertTrue(ItemStack.isSameItemSameComponents(unavailable, stack));
		assertEquals(1, stack.getCount());
	}

	@Test
	void getCapabilityRetainedHandlerReportsFluidAfterStackCountIsRestored() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		stack.setCount(2);
		capability.getTanks();
		stack.setCount(1);

		int tanks = capability.getTanks();
		FluidStack fluid = capability.getFluidInTank(0);

		assertEquals(1, tanks);
		assertTrue(fluid.is(Fluids.WATER));
		assertEquals(1000, fluid.getAmount());
	}

	@Test
	void getCapabilityRetainedHandlerReportsFluidAfterMissingLinkedEndpointIsRemoved() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		capability.getTanks();
		stack.remove(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT);

		int tanks = capability.getTanks();
		FluidStack fluid = capability.getFluidInTank(0);

		assertEquals(1, tanks);
		assertTrue(fluid.is(Fluids.WATER));
		assertEquals(1000, fluid.getAmount());
	}

	@Test
	void drainRetainedItemCapabilityResumesAfterStackCountIsRestored() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		capability.fill(water, IFluidHandler.FluidAction.EXECUTE);
		stack.setCount(2);
		capability.getTanks();
		stack.setCount(1);

		FluidStack drained = capability.drain(water, IFluidHandler.FluidAction.EXECUTE);

		assertTrue(drained.is(Fluids.WATER));
		assertEquals(1000, drained.getAmount());
		assertTrue(capability.getFluidInTank(0).isEmpty());
	}

	@Test
	void drainRetainedItemCapabilityResumesAfterMissingLinkedEndpointIsRemoved() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		capability.fill(water, IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		capability.getTanks();
		stack.remove(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT);

		FluidStack drained = capability.drain(water, IFluidHandler.FluidAction.EXECUTE);

		assertTrue(drained.is(Fluids.WATER));
		assertEquals(1000, drained.getAmount());
		assertTrue(capability.getFluidInTank(0).isEmpty());
	}

	@Test
	void fillRetainedItemCapabilityIgnoresLockMetadataOnAnUnpackedItem() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		stack.set(ModDataComponents.LOCKED, true);

		int filled = capability.fill(water, IFluidHandler.FluidAction.EXECUTE);

		assertEquals(1000, filled);
		assertTrue(FluidStack.matches(water, capability.getFluidInTank(0)));
		assertFalse(stack.has(ModDataComponents.TANK_FLUID_MEMORY));
	}

	@Test
	void fillRetainedItemCapabilityExecutesAfterUnlocking() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		stack.set(ModDataComponents.LOCKED, true);
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		stack.set(ModDataComponents.LOCKED, false);

		int filled = capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);

		assertEquals(1000, filled);
		assertTrue(capability.getFluidInTank(0).is(Fluids.WATER));
		assertEquals(1000, capability.getFluidInTank(0).getAmount());
	}

	@Test
	void fillRetainedItemCapabilitySimulatesAfterUnlockingWithoutChangingContents() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		stack.set(ModDataComponents.LOCKED, true);
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		stack.set(ModDataComponents.LOCKED, false);
		ItemStack empty = stack.copy();

		int filled = capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.SIMULATE);

		assertEquals(1000, filled);
		assertTrue(capability.getFluidInTank(0).isEmpty());
		assertTrue(ItemStack.isSameItemSameComponents(empty, stack));
	}

	@Test
	void isFluidValidRetainedItemCapabilityAcceptsWaterOnAnUnpackedEmptyItem() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		stack.set(ModDataComponents.LOCKED, true);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);

		boolean valid = capability.isFluidValid(0, water);

		assertTrue(valid);
	}

	@Test
	void isFluidValidRetainedItemCapabilityAcceptsLavaOnAnUnpackedEmptyItem() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		stack.set(ModDataComponents.LOCKED, true);
		FluidStack lava = new FluidStack(Fluids.LAVA, 1000);

		boolean valid = capability.isFluidValid(0, lava);

		assertTrue(valid);
	}

	@Test
	void isFluidValidRetainedItemCapabilityAcceptsMatchingContentsWhenLocked() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		capability.fill(water, IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModDataComponents.LOCKED, true);

		boolean valid = capability.isFluidValid(0, water);

		assertTrue(valid);
	}

	@Test
	void isFluidValidRetainedItemCapabilityRejectsDifferentContentsWhenLocked() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModDataComponents.LOCKED, true);
		FluidStack lava = new FluidStack(Fluids.LAVA, 1000);

		boolean valid = capability.isFluidValid(0, lava);

		assertFalse(valid);
	}

	@Test
	void fillRetainedItemCapabilityAcceptsMatchingContentsWhenLocked() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModDataComponents.LOCKED, true);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);

		int filled = capability.fill(water, IFluidHandler.FluidAction.EXECUTE);

		assertEquals(1000, filled);
		assertTrue(capability.getFluidInTank(0).is(Fluids.WATER));
		assertEquals(2000, capability.getFluidInTank(0).getAmount());
	}

	@Test
	void fillRetainedItemCapabilityRejectsDifferentContentsWhenLocked() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModDataComponents.LOCKED, true);
		FluidStack lava = new FluidStack(Fluids.LAVA, 1000);
		ItemStack original = stack.copy();

		int filled = capability.fill(lava, IFluidHandler.FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertTrue(capability.getFluidInTank(0).is(Fluids.WATER));
		assertEquals(1000, capability.getFluidInTank(0).getAmount());
		assertTrue(ItemStack.isSameItemSameComponents(original, stack));
	}

	@Test
	void drainRetainedItemCapabilityByAmountSimulatesLockedStorageWithoutChangingContents() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		capability.fill(water, IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModDataComponents.LOCKED, true);
		ItemStack original = stack.copy();

		FluidStack drained = capability.drain(1000, IFluidHandler.FluidAction.SIMULATE);

		assertTrue(drained.is(Fluids.WATER));
		assertEquals(1000, drained.getAmount());
		assertEquals(1000, capability.getFluidInTank(0).getAmount());
		assertTrue(ItemStack.isSameItemSameComponents(original, stack));
	}

	@Test
	void drainRetainedItemCapabilityByResourceSimulatesLockedStorageWithoutChangingContents() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		capability.fill(water, IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModDataComponents.LOCKED, true);
		ItemStack original = stack.copy();

		FluidStack drained = capability.drain(water, IFluidHandler.FluidAction.SIMULATE);

		assertTrue(drained.is(Fluids.WATER));
		assertEquals(1000, drained.getAmount());
		assertEquals(1000, capability.getFluidInTank(0).getAmount());
		assertTrue(ItemStack.isSameItemSameComponents(original, stack));
	}

	@Test
	void drainRetainedItemCapabilityByAmountExecutesOnLockedStorage() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModDataComponents.LOCKED, true);

		FluidStack drained = capability.drain(1000, IFluidHandler.FluidAction.EXECUTE);

		assertTrue(drained.is(Fluids.WATER));
		assertEquals(1000, drained.getAmount());
		assertTrue(capability.getFluidInTank(0).isEmpty());
	}

	@Test
	void drainRetainedItemCapabilityByResourceExecutesOnLockedStorage() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		capability.fill(water, IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModDataComponents.LOCKED, true);

		FluidStack drained = capability.drain(water, IFluidHandler.FluidAction.EXECUTE);

		assertTrue(drained.is(Fluids.WATER));
		assertEquals(1000, drained.getAmount());
		assertTrue(capability.getFluidInTank(0).isEmpty());
	}

	@Test
	void fillRetainedItemCapabilityAcceptsAnUnpackedItemAfterDraining() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		capability.fill(water, IFluidHandler.FluidAction.EXECUTE);
		stack.set(ModDataComponents.LOCKED, true);
		capability.drain(1000, IFluidHandler.FluidAction.EXECUTE);

		int filled = capability.fill(water, IFluidHandler.FluidAction.EXECUTE);

		assertEquals(1000, filled);
		assertTrue(FluidStack.matches(water, capability.getFluidInTank(0)));
	}

	@Test
	void onItemUseFirstConsumesOnlyOneMatchingPortableTankInCreative() {
		ServerLevel level = mock(ServerLevel.class);
		when(level.getBlockState(any())).thenReturn(Blocks.AIR.defaultBlockState());
		ServerPlayer player = mock(ServerPlayer.class);
		when(player.isCreative()).thenReturn(true);
		ItemStack stack = spy(new ItemStack(ModBlocks.TANK_ITEM.get(), 64));
		stack.set(ModDataComponents.TANK_HEIGHT, 1);
		BlockPlaceContext context = new BlockPlaceContext(level, player, InteractionHand.MAIN_HAND, stack,
				new BlockHitResult(Vec3.atCenterOf(BlockPos.ZERO), Direction.UP, BlockPos.ZERO, false));
		doReturn(InteractionResult.SUCCESS).when(stack).useOn(context);

		InteractionResult result = stack.getItem().onItemUseFirst(stack, context);

		assertEquals(InteractionResult.SUCCESS, result);
		assertEquals(63, stack.getCount());
		assertEquals(1, stack.get(ModDataComponents.TANK_HEIGHT));
		verify(player, never()).setItemInHand(any(), any());
	}

	@Test
	void tryFillContainerAndStowSplitsOneTankWithoutMultiplyingFluidAcrossTheStack() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get(), 64);
		TankStorageWrapper source = wrapper(TankTier.IRON, 1, new AtomicBoolean());
		source.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 2000), IFluidHandler.FluidAction.EXECUTE);
		ItemStackHandler inventory = new ItemStackHandler(1);

		FluidActionResult result = FluidUtil.tryFillContainerAndStow(stack, source.getTankFluidHandler(), inventory, 1000, null, true);

		assertTrue(result.isSuccess());
		assertEquals(63, result.getResult().getCount());
		assertFalse(result.getResult().has(ModCoreDataComponents.FLUID_CONTENTS));
		assertEquals(64, stack.getCount());
		assertFalse(stack.has(ModCoreDataComponents.FLUID_CONTENTS));
		assertEquals(1, inventory.getStackInSlot(0).getCount());
		assertEquals(1000, TankItemStorageWrapper.getCapability(inventory.getStackInSlot(0)).getFluidInTank(0).getAmount());
		assertEquals(1000, source.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void fillItemCapabilityRejectsStackedPhysicalContainers() {
		ItemStack stack = new ItemStack(ModBlocks.TANK_ITEM.get(), 64);
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(stack);

		int filled = capability.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertFalse(stack.has(ModCoreDataComponents.FLUID_CONTENTS));
	}

	@Test
	void getExternalFluidHandlerExposesSynchronizedClientContentsForStandardFluidTooltips() {
		Level level = mock(Level.class);
		when(level.isClientSide()).thenReturn(true);
		when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
		TankBlockEntity tank = new TankBlockEntity(BlockPos.ZERO, ModBlocks.IRON_TANK.get().defaultBlockState());
		tank.setLevel(level);
		tank.getStorageWrapper().getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 6000), IFluidHandler.FluidAction.EXECUTE);
		tank.onLoad();

		IFluidHandler capability = tank.getExternalFluidHandler(null);

		assertNotNull(capability);
		assertEquals(6000, capability.getFluidInTank(0).getAmount());
		assertEquals(16000, capability.getTankCapacity(0));
	}

	@Test
	void clearContentRemovesFluidBeforeCapacityProvidingUpgrades() {
		ServerLevel level = mock(ServerLevel.class);
		when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
		TankBlockEntity tank = new TankBlockEntity(BlockPos.ZERO, ModBlocks.IRON_TANK.get().defaultBlockState());
		tank.setLevel(level);
		tank.getStorageWrapper().getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
		tank.getStorageWrapper().getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 30000), IFluidHandler.FluidAction.EXECUTE);

		tank.clearContent();

		assertTrue(tank.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).isEmpty());
		assertTrue(tank.getStorageWrapper().getUpgradeHandler().getStackInSlot(0).isEmpty());
	}

	@Test
	void tickExperiencePumpWaitsForCooldownBeforeTakingMoreExperience() {
		ExperiencePump tank = experiencePumpAfterFirstTransfer();

		tank.pump().tick(tank.player(), tank.level(), BlockPos.ZERO);

		assertEquals(1000, tank.wrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		verify(tank.player(), never()).giveExperiencePoints(anyInt());
	}

	@Test
	void tickExperiencePumpResumesAtTheBaseLimitAfterCooldown() {
		ExperiencePump tank = experiencePumpAfterFirstTransfer();
		when(tank.level().getGameTime()).thenReturn(105L);

		tank.pump().tick(tank.player(), tank.level(), BlockPos.ZERO);

		assertEquals(2000, tank.wrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		verify(tank.player()).giveExperiencePoints(-50);
	}

	@Test
	void tickExperiencePumpUsesTheNewStackUpgradeLimitAfterCooldown() {
		ExperiencePump tank = experiencePumpAfterFirstTransfer();
		tank.wrapper().getUpgradeHandler().setStackInSlot(1, new ItemStack(ModItems.STACK_UPGRADE_TIER_5.get()));
		when(tank.level().getGameTime()).thenReturn(105L);

		tank.pump().tick(tank.player(), tank.level(), BlockPos.ZERO);

		assertEquals(4200, tank.wrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		verify(tank.player()).giveExperiencePoints(-160);
	}

	private static ExperiencePump experiencePumpAfterFirstTransfer() {
		TankStorageWrapper wrapper = wrapper(TankTier.IRON, 5, new AtomicBoolean());
		wrapper.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.XP_PUMP_UPGRADE.get()));
		XpPumpUpgradeWrapper pump = wrapper.getUpgradeHandler().getTypeWrappers(XpPumpUpgradeItem.TYPE).getFirst();
		pump.setMendItems(false);
		ServerPlayer player = mock(ServerPlayer.class);
		player.experienceLevel = 114;
		Level level = mock(Level.class);
		when(level.getGameTime()).thenReturn(100L);
		pump.tick(player, level, BlockPos.ZERO);
		clearInvocations(player);
		return new ExperiencePump(wrapper, pump, player, level);
	}

	private record ExperiencePump(TankStorageWrapper wrapper, XpPumpUpgradeWrapper pump, ServerPlayer player, Level level) {
	}

	@Test
	void tickExperiencePumpTakesOneRateLimitedBatchFromLevel114() {
		TankStorageWrapper wrapper = wrapper(TankTier.IRON, 5, new AtomicBoolean());
		wrapper.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.XP_PUMP_UPGRADE.get()));
		XpPumpUpgradeWrapper pump = wrapper.getUpgradeHandler().getTypeWrappers(XpPumpUpgradeItem.TYPE).getFirst();
		pump.setMendItems(false);
		ServerPlayer player = mock(ServerPlayer.class);
		player.experienceLevel = 114;
		Level level = mock(Level.class);
		when(level.getGameTime()).thenReturn(100L);

		pump.tick(player, level, BlockPos.ZERO);

		assertEquals(1000, wrapper.getTankFluidHandler().getFluidInTank(0).getAmount());
		verify(player).giveExperiencePoints(-50);
	}

	@ParameterizedTest
	@MethodSource("fillLimits")
	void fillAppliesTheConfiguredAutomaticTransferLimit(TransferLimit params) {
		TankFluidHandler handler = transferTank(params.upgrade());

		int transferred = handler.fill(new FluidStack(Fluids.WATER, 100000), params.action(), params.ignoreLimit());

		assertEquals(params.transferred(), transferred);
		assertEquals(params.remaining(), handler.getFluidInTank(0).getAmount());
	}

	@ParameterizedTest
	@MethodSource("drainLimits")
	void drainAppliesTheConfiguredAutomaticTransferLimit(TransferLimit params) {
		TankFluidHandler handler = transferTank(params.upgrade());
		handler.fill(new FluidStack(Fluids.WATER, 100000), IFluidHandler.FluidAction.EXECUTE, true);

		FluidStack drained = handler.drain(100000, params.action(), params.ignoreLimit());

		assertEquals(params.transferred(), drained.getAmount());
		assertEquals(params.remaining(), handler.getFluidInTank(0).getAmount());
	}

	private static TankFluidHandler transferTank(ItemStack upgrade) {
		TankStorageWrapper wrapper = wrapper(TankTier.IRON, 5, new AtomicBoolean());
		wrapper.getUpgradeHandler().setStackInSlot(0, upgrade.copy());
		return wrapper.getTankFluidHandler();
	}

	@Test
	void fillThroughARetainedExternalHandlerRejectsInsertionAfterOwnerRemoval() {
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		RemovedTankOwner removed = removedTankOwner(water);

		int filled = removed.retained().fill(water, IFluidHandler.FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertEquals(0, removed.retained().getTanks());
		assertTrue(FluidStack.matches(water, removed.owner().getStorageWrapper().getTankFluidHandler().getFluidInTank(0)));
	}

	@Test
	void drainThroughARetainedExternalHandlerRejectsExtractionAfterOwnerRemoval() {
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		RemovedTankOwner removed = removedTankOwner(water);

		FluidStack drained = removed.retained().drain(1000, IFluidHandler.FluidAction.EXECUTE);

		assertTrue(drained.isEmpty());
		assertEquals(0, removed.retained().getTanks());
		assertTrue(FluidStack.matches(water, removed.owner().getStorageWrapper().getTankFluidHandler().getFluidInTank(0)));
	}

	private static RemovedTankOwner removedTankOwner(FluidStack contents) {
		ServerLevel level = mock(ServerLevel.class);
		when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
		TankBlockEntity tank = new TankBlockEntity(BlockPos.ZERO, ModBlocks.IRON_TANK.get().defaultBlockState());
		tank.setLevel(level);
		tank.onLoad();
		IFluidHandler retained = tank.getExternalFluidHandler(null);
		retained.fill(contents, IFluidHandler.FluidAction.EXECUTE);
		tank.setRemoved();
		return new RemovedTankOwner(tank, retained);
	}

	private record RemovedTankOwner(TankBlockEntity owner, IFluidHandler retained) {
	}

	@ParameterizedTest
	@ValueSource(ints = {1, 2, 3, 4})
	void onItemUseFirstRestoresExistingGroupMetadataAfterCancelledExtension(int height) {
		ServerLevel level = mock(ServerLevel.class);
		when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
		when(level.dimension()).thenReturn(Level.OVERWORLD);
		when(level.hasChunkAt(any())).thenReturn(true);
		Map<BlockPos, TankBlockEntity> members = new HashMap<>();
		for (int index = 0; index <= height; index++) {
			BlockPos pos = BlockPos.ZERO.above(index);
			TankBlockEntity segment = new TankBlockEntity(pos, ModBlocks.IRON_TANK.get().defaultBlockState());
			segment.setLevel(level);
			members.put(pos, segment);
		}
		when(level.getBlockEntity(any())).thenAnswer(invocation -> members.get(invocation.getArgument(0)));
		when(level.getBlockState(any())).thenReturn(ModBlocks.IRON_TANK.get().defaultBlockState());
		TankBlockEntity primary = members.get(BlockPos.ZERO);
		primary.configureGroup(height);
		primary.getStorageWrapper().getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		ItemStack stack = spy(new ItemStack(ModBlocks.IRON_TANK_ITEM.get()));
		TankItemStorageWrapper incoming = new TankItemStorageWrapper(stack);
		incoming.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
		incoming.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 20000), IFluidHandler.FluidAction.EXECUTE);
		BlockPos top = BlockPos.ZERO.above(height - 1);
		BlockPlaceContext context = new BlockPlaceContext(level, null, InteractionHand.MAIN_HAND, stack,
				new BlockHitResult(Vec3.atCenterOf(top), Direction.UP, top, false));
		doAnswer(invocation -> {
			primary.extendWith(stack);
			// Unchanged BOTTOM/MIDDLE states retain their updated NBT after block-state rollback.
			members.remove(BlockPos.ZERO.above(height));
			return InteractionResult.FAIL;
		}).when(stack).useOn(context);

		InteractionResult result = stack.getItem().onItemUseFirst(stack, context);

		assertEquals(InteractionResult.FAIL, result);
		assertEquals(height, primary.getHeight());
		assertEquals(16000 * height, primary.getStorageWrapper().getCapacity());
		assertEquals(1000, primary.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		assertTrue(primary.getStorageWrapper().getUpgradeHandler().getStackInSlot(0).isEmpty());
		for (TankBlockEntity segment : members.values()) {
			assertSame(primary, segment.getPrimary().orElseThrow());
			assertEquals(height, segment.getHeight());
		}
	}

	@Test
	void fillThroughRetainedControllerUsesTheTankAndIgnoresOrdinaryStorage() {
		NativeMembership controller = controllerWithTankAndOrdinaryStorage();

		int filled = controller.retained().fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);

		assertEquals(1, controller.retained().getTanks());
		assertEquals(1000, filled);
		verifyNoInteractions(controller.ordinary());
	}

	@Test
	void fillThroughRetainedControllerRejectsFluidAfterTheTankIsRemoved() {
		NativeMembership controller = controllerWithTankAndOrdinaryStorage();
		controller.members().remove(controller.tank());

		int filled = controller.retained().fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);

		assertEquals(0, controller.retained().getTanks());
		assertEquals(0, filled);
		verifyNoInteractions(controller.ordinary());
	}

	private static NativeMembership controllerWithTankAndOrdinaryStorage() {
		ServerLevel level = mock(ServerLevel.class);
		when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
		TankBlockEntity tank = new TankBlockEntity(BlockPos.ZERO, ModBlocks.IRON_TANK.get().defaultBlockState());
		tank.setLevel(level);
		tank.onLoad();
		StorageBlockEntity ordinary = mock(StorageBlockEntity.class);
		List<IControllableStorage> members = new ArrayList<>(List.of(ordinary, tank));
		ControllerBlockEntity controller = new ControllerBlockEntity(BlockPos.ZERO.west(), ModBlocks.CONTROLLER.get().defaultBlockState()) {
			@Override
			protected List<IControllableStorage> getLoadedStorageRepresentatives() {
				return members;
			}
		};
		controller.setLevel(level);
		IFluidHandler retained = controller.getExternalFluidHandler(null);
		return new NativeMembership(retained, members, tank, ordinary);
	}

	private record NativeMembership(IFluidHandler retained, List<IControllableStorage> members, TankBlockEntity tank, StorageBlockEntity ordinary) {
	}

	@Test
	void drainUsesAReaddedMemberThroughTheRetainedControllerHandler() {
		ServerLevel level = mock(ServerLevel.class);
		when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
		TankBlockEntity tank = new TankBlockEntity(BlockPos.ZERO, ModBlocks.IRON_TANK.get().defaultBlockState());
		tank.setLevel(level);
		tank.onLoad();
		tank.getStorageWrapper().getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		List<IControllableStorage> members = new ArrayList<>(List.of(tank));
		ControllerBlockEntity controller = new ControllerBlockEntity(BlockPos.ZERO.west(), ModBlocks.CONTROLLER.get().defaultBlockState()) {
			@Override
			protected List<IControllableStorage> getLoadedStorageRepresentatives() {
				return members;
			}
		};
		controller.setLevel(level);
		IFluidHandler retained = controller.getExternalFluidHandler(null);
		members.clear();
		retained.getTanks();
		members.add(tank);

		FluidStack drained = retained.drain(1000, IFluidHandler.FluidAction.EXECUTE);

		assertEquals(1000, drained.getAmount());
		assertTrue(drained.is(Fluids.WATER));
		assertTrue(tank.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@ParameterizedTest
	@MethodSource("voidFilters")
	void fillAppliesInstalledVoidFluidFilters(VoidFilter params) {
		AtomicBoolean locked = new AtomicBoolean();
		TankStorageWrapper wrapper = wrapper(TankTier.IRON, 1, locked);
		wrapper.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.ADVANCED_VOID_UPGRADE.get()));
		VoidUpgradeWrapper voidUpgrade = wrapper.getUpgradeHandler().getTypeWrappers(VoidUpgradeItem.TYPE).getFirst();
		voidUpgrade.getFilterLogic().setAllowList(true);
		voidUpgrade.getFluidFilterLogic().setFluid(0, new FluidStack(Fluids.WATER, 1));
		voidUpgrade.setVoidType(params.type());
		IFluidHandler fluid = wrapper.getTankFluidHandler();
		fluid.fill(new FluidStack(Fluids.WATER, params.initialWater()), IFluidHandler.FluidAction.EXECUTE);
		locked.set(params.locked());

		int accepted = fluid.fill(params.incoming(), params.action());

		assertEquals(params.accepted(), accepted);
		assertEquals(params.stored(), fluid.getFluidInTank(0).getAmount());
	}

	@ParameterizedTest
	@MethodSource("magnetItems")
	void pickupRejectsItemsWhileTheMagnetRetainsXpSupport(Item item) {
		TankStorageWrapper wrapper = wrapper(TankTier.IRON, 1, new AtomicBoolean());
		wrapper.getUpgradeHandler().setStackInSlot(0, new ItemStack(item));
		MagnetUpgradeWrapper magnet = wrapper.getUpgradeHandler().getTypeWrappers(MagnetUpgradeItem.TYPE).getFirst();
		magnet.setPickupItems(true);
		ItemStack input = new ItemStack(Items.DIAMOND, 3);

		ItemStack remaining = magnet.pickup(null, input, false);

		assertFalse(magnet.supportsItemPickup());
		assertFalse(magnet.shouldPickupItems());
		assertTrue(magnet.shouldPickupXp());
		assertSame(input, remaining);
		assertEquals(0, wrapper.getInventoryHandler().getSlots());
	}

	@ParameterizedTest
	@MethodSource("pumpItems")
	void canAddUpgradeToAllowsPumpsInATank(Item item) {
		TankStorageWrapper tank = wrapper(TankTier.IRON, 1, new AtomicBoolean());

		boolean allowed = ((IUpgradeItem<?>) item).canAddUpgradeTo(tank, new ItemStack(item), true, true).successful();

		assertTrue(allowed);
	}

	@ParameterizedTest
	@MethodSource("pumpItems")
	void canAddUpgradeToRejectsPumpsInABarrel(Item item) {
		StorageWrapper barrel = new BarrelBlockEntity(BlockPos.ZERO, ModBlocks.BARREL.get().defaultBlockState()).getStorageWrapper();

		boolean allowed = ((IUpgradeItem<?>) item).canAddUpgradeTo(barrel, new ItemStack(item), true, true).successful();

		assertFalse(allowed);
	}

	@ParameterizedTest
	@MethodSource("otherPumpTargets")
	void canAddUpgradeToUsesTheOtherStoragesDeclaredContents(Item item, StorageContentsType supported, boolean expected) {
		IStorageWrapper otherStorage = mock(IStorageWrapper.class);
		when(otherStorage.getDisplayName()).thenReturn(Component.literal("Other storage"));
		when(otherStorage.getStorageType()).thenReturn("tank");
		when(otherStorage.getUpgradeHandler()).thenReturn(mock(UpgradeHandler.class));
		when(otherStorage.getSupportedContents()).thenReturn(Set.of(supported));

		boolean allowed = ((IUpgradeItem<?>) item).canAddUpgradeTo(otherStorage, new ItemStack(item), true, true).successful();

		assertEquals(expected, allowed);
	}

	@ParameterizedTest
	@MethodSource("pumpItems")
	void insertItemRejectsStoragePumpsInOrdinaryStorage(Item item) {
		StorageWrapper barrel = new BarrelBlockEntity(BlockPos.ZERO, ModBlocks.BARREL.get().defaultBlockState()).getStorageWrapper();
		ItemStack pump = new ItemStack(item);

		ItemStack rejected = barrel.getUpgradeHandler().insertItem(0, pump, false);

		assertTrue(ItemStack.isSameItemSameComponents(pump, rejected));
		assertFalse(barrel.getUpgradeHandler().isItemValid(0, pump));
		assertTrue(wrapper(TankTier.IRON, 1, new AtomicBoolean()).getUpgradeHandler().isItemValid(0, pump));
	}

	@ParameterizedTest
	@MethodSource("allowedUpgrades")
	void isItemValidRestrictsTankUpgradesToFluidCompatibleItems(AllowedUpgrade params) {
		TankStorageWrapper tank = wrapper(TankTier.IRON, 1, new AtomicBoolean());
		ItemStack stack = new ItemStack(params.item());

		boolean allowed = tank.getUpgradeHandler().isItemValid(0, stack);

		assertFalse(stack.isEmpty());
		assertEquals(params.allowed(), allowed);
	}

	private static Stream<Item> pumpItems() {
		return Stream.of(ModItems.PUMP_UPGRADE.get(), ModItems.ADVANCED_PUMP_UPGRADE.get(), ModItems.XP_PUMP_UPGRADE.get());
	}

	private static Stream<Item> magnetItems() {
		return Stream.of(ModItems.MAGNET_UPGRADE.get(), ModItems.ADVANCED_MAGNET_UPGRADE.get());
	}

	private static Stream<Arguments> otherPumpTargets() {
		return pumpItems().flatMap(item -> Stream.of(Arguments.of(item, StorageContentsType.ITEM, false), Arguments.of(item, StorageContentsType.FLUID, true)));
	}
	private record AllowedUpgrade(Item item, boolean allowed) {
	}
	private record TransferLimit(ItemStack upgrade, boolean ignoreLimit, IFluidHandler.FluidAction action, int transferred, int remaining) {
	}
	private record VoidFilter(VoidType type, FluidStack incoming, int initialWater, boolean locked, IFluidHandler.FluidAction action, int accepted,
			int stored) {
	}

	private static Stream<AllowedUpgrade> allowedUpgrades() {
		Stream<Item> allowed = Stream.concat(pumpItems(), Stream.concat(magnetItems(),
				Stream.of(ModItems.VOID_UPGRADE.get(), ModItems.ADVANCED_VOID_UPGRADE.get(), ModItems.STACK_UPGRADE_TIER_1.get())));
		Stream<Item> forbidden = Stream.of("tank_upgrade", "battery_upgrade")
				.map(name -> BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("sophisticatedbackpacks", name)));
		return Stream.concat(allowed.map(item -> new AllowedUpgrade(item, true)),
				Stream.concat(forbidden, Stream.of(ModItems.SMELTING_UPGRADE.get(), ModItems.STACK_DOWNGRADE_TIER_1.get(), Items.DIAMOND))
						.map(item -> new AllowedUpgrade(item, false)));
	}

	private static Stream<TransferLimit> fillLimits() {
		ItemStack upgrade = new ItemStack(ModItems.STACK_UPGRADE_TIER_5.get());
		return Stream.of(new TransferLimit(ItemStack.EMPTY, false, IFluidHandler.FluidAction.EXECUTE, 1000, 1000),
				new TransferLimit(ItemStack.EMPTY, false, IFluidHandler.FluidAction.SIMULATE, 1000, 0),
				new TransferLimit(ItemStack.EMPTY, true, IFluidHandler.FluidAction.EXECUTE, 80000, 80000),
				new TransferLimit(ItemStack.EMPTY, true, IFluidHandler.FluidAction.SIMULATE, 80000, 0),
				new TransferLimit(upgrade, false, IFluidHandler.FluidAction.EXECUTE, 3200, 3200),
				new TransferLimit(upgrade, false, IFluidHandler.FluidAction.SIMULATE, 3200, 0),
				new TransferLimit(upgrade, true, IFluidHandler.FluidAction.EXECUTE, 100000, 100000),
				new TransferLimit(upgrade, true, IFluidHandler.FluidAction.SIMULATE, 100000, 0));
	}

	private static Stream<TransferLimit> drainLimits() {
		ItemStack upgrade = new ItemStack(ModItems.STACK_UPGRADE_TIER_5.get());
		return Stream.of(new TransferLimit(ItemStack.EMPTY, false, IFluidHandler.FluidAction.EXECUTE, 1000, 79000),
				new TransferLimit(ItemStack.EMPTY, false, IFluidHandler.FluidAction.SIMULATE, 1000, 80000),
				new TransferLimit(ItemStack.EMPTY, true, IFluidHandler.FluidAction.EXECUTE, 80000, 0),
				new TransferLimit(ItemStack.EMPTY, true, IFluidHandler.FluidAction.SIMULATE, 80000, 80000),
				new TransferLimit(upgrade, false, IFluidHandler.FluidAction.EXECUTE, 3200, 96800),
				new TransferLimit(upgrade, false, IFluidHandler.FluidAction.SIMULATE, 3200, 100000),
				new TransferLimit(upgrade, true, IFluidHandler.FluidAction.EXECUTE, 100000, 0),
				new TransferLimit(upgrade, true, IFluidHandler.FluidAction.SIMULATE, 100000, 100000));
	}

	private static Stream<VoidFilter> voidFilters() {
		FluidStack water = new FluidStack(Fluids.WATER, 20000);
		FluidStack lava = new FluidStack(Fluids.LAVA, 20000);
		return Stream.of(new VoidFilter(VoidType.STORAGE_OVERFLOW, water, 0, false, IFluidHandler.FluidAction.SIMULATE, 20000, 0),
				new VoidFilter(VoidType.STORAGE_OVERFLOW, water, 0, false, IFluidHandler.FluidAction.EXECUTE, 20000, 16000),
				new VoidFilter(VoidType.STORAGE_OVERFLOW, lava, 16000, false, IFluidHandler.FluidAction.EXECUTE, 0, 16000),
				new VoidFilter(VoidType.STORAGE_OVERFLOW, lava, 0, false, IFluidHandler.FluidAction.EXECUTE, 16000, 16000),
				new VoidFilter(VoidType.ALWAYS, water, 0, false, IFluidHandler.FluidAction.EXECUTE, 20000, 0),
				new VoidFilter(VoidType.ALWAYS, water, 0, true, IFluidHandler.FluidAction.EXECUTE, 0, 0));
	}

	private static Config.Server.TankConfig tankConfig(TankTier tier) {
		return switch (tier) {
			case WOOD -> Config.SERVER.woodTank;
			case COPPER -> Config.SERVER.copperTank;
			case IRON -> Config.SERVER.ironTank;
			case GOLD -> Config.SERVER.goldTank;
			case DIAMOND -> Config.SERVER.diamondTank;
			case NETHERITE -> Config.SERVER.netheriteTank;
		};
	}

	private static TankStorageWrapper upgradedWrapper(TankTier tier, int height) {
		TankStorageWrapper wrapper = wrapper(tier, height, new AtomicBoolean());
		wrapper.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
		return wrapper;
	}

	private static MockedStatic<RegistryHelper> registry() {
		MockedStatic<RegistryHelper> registry = mockStatic(RegistryHelper.class, CALLS_REAL_METHODS);
		registry.when(RegistryHelper::getRegistryAccess).thenReturn(Optional.of(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)));
		return registry;
	}

	private static TankStorageWrapper wrapper(TankTier tier, int height, AtomicBoolean locked) {
		return new TankStorageWrapper(() -> {
		}, () -> {
		}, () -> tier, () -> height, () -> RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY), locked::get) {
			@Override
			protected void onUpgradeRefresh() {
			}
			@Override
			public String getStorageType() {
				return "tank";
			}
			@Override
			public Component getDisplayName() {
				return Component.literal("Tank");
			}
		};
	}
}
