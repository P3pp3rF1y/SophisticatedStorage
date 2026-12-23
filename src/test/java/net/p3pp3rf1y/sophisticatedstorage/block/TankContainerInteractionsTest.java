package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.p3pp3rf1y.sophisticatedcore.init.ModFluids;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageEndpointAdapter.Compatibility;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageHostDescriptor;
import net.p3pp3rf1y.sophisticatedcore.upgrades.tank.TankContainerHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.voiding.VoidType;
import net.p3pp3rf1y.sophisticatedcore.upgrades.voiding.VoidUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.upgrades.voiding.VoidUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TankContainerInteractionsTest {
	private MockedStatic<RegistryHelper> registry;

	@BeforeEach
	void mockRegistryAccess() {
		registry = registry();
	}

	@AfterEach
	void closeRegistryMock() {
		registry.close();
	}
	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageLinkedCapabilitiesTest.bootstrapMinecraft();
	}

	@AfterAll
	static void clearConfig() {
		StorageLinkedCapabilitiesTest.clearConfig();
	}

	@ParameterizedTest
	@MethodSource("containerParams")
	void interactWithCursorStackEmptiesOneContainerIntoTheTank(ContainerParams params) {
		TankStorageWrapper storage = storage();
		AtomicReference<ItemStack> carried = new AtomicReference<>(params.filled.copy());

		storage.getContainerHandler().interactWithCursorStack(carried.get(), carried::set);

		assertTrue(ItemStack.isSameItemSameComponents(params.empty, carried.get()));
		assertTrue(FluidStack.matches(params.fluid, storage.getTankFluidHandler().getFluidInTank(0)));
	}

	@ParameterizedTest
	@MethodSource("containerParams")
	void interactWithCursorStackFillsOneContainerFromTheTank(ContainerParams params) {
		TankStorageWrapper storage = storage();
		storage.getTankFluidHandler().fill(params.fluid, FluidAction.EXECUTE);
		AtomicReference<ItemStack> carried = new AtomicReference<>(params.empty.copy());

		storage.getContainerHandler().interactWithCursorStack(carried.get(), carried::set);

		assertTrue(ItemStack.isSameItemSameComponents(params.filled, carried.get()));
		assertTrue(storage.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	private static Stream<ContainerParams> containerParams() {
		return Stream.of(new ContainerParams(new ItemStack(Items.WATER_BUCKET), new ItemStack(Items.BUCKET), new FluidStack(Fluids.WATER, 1000)),
				new ContainerParams(PotionContents.createItemStack(Items.POTION, Potions.WATER), new ItemStack(Items.GLASS_BOTTLE),
						new FluidStack(Fluids.WATER, 250)),
				new ContainerParams(new ItemStack(Items.EXPERIENCE_BOTTLE), new ItemStack(Items.GLASS_BOTTLE), new FluidStack(ModFluids.XP_STILL.get(), 160)));
	}

	private record ContainerParams(ItemStack filled, ItemStack empty, FluidStack fluid) {
	}

	@Test
	void interactWithContainerLearnsFluidFromTheCursorInAnUnconfiguredLockedTank() {
		TankStorageWrapper storage = storage();
		storage.updateFluidLock(true);
		AtomicReference<ItemStack> carried = new AtomicReference<>(new ItemStack(Items.WATER_BUCKET));

		storage.interactWithContainer(carried.get(), carried::set, true);

		assertTrue(carried.get().is(Items.BUCKET));
		assertTrue(FluidStack.matches(new FluidStack(Fluids.WATER, 1000), storage.getTankFluidHandler().getFluidInTank(0)));
	}

	@Test
	void fillAcceptsWaterAfterDrainingTheFluidLearnedFromTheCursor() {
		TankStorageWrapper storage = storage();
		storage.updateFluidLock(true);
		storage.interactWithContainer(new ItemStack(Items.WATER_BUCKET), stack -> {
		}, true);
		IFluidHandler automation = storage.getFluidAccess(() -> true, false);
		automation.drain(1000, FluidAction.EXECUTE);

		int refilled = automation.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(1000, refilled);
	}

	@Test
	void tickContainersLeavesInputUntouchedWhenTheEndpointLockRejectsIt() {
		TankStorageWrapper storage = storage();
		storage.updateFluidLock(true);
		IItemHandlerModifiable inventory = storage.getContainerInventory();
		inventory.setStackInSlot(TankContainerHandler.INPUT_SLOT, new ItemStack(Items.WATER_BUCKET));

		storage.tickContainers(0, true);

		assertTrue(storage.getTankFluidHandler().getFluidInTank(0).isEmpty());
		assertTrue(inventory.getStackInSlot(TankContainerHandler.INPUT_SLOT).is(Items.WATER_BUCKET));
	}

	@Test
	void tickContainersDoesNotStartCooldownWhenTheEndpointLockRejectsInput() {
		TankStorageWrapper storage = storage();
		storage.updateFluidLock(true);
		IItemHandlerModifiable inventory = storage.getContainerInventory();
		inventory.setStackInSlot(TankContainerHandler.INPUT_SLOT, new ItemStack(Items.WATER_BUCKET));
		storage.tickContainers(0, true);
		storage.updateFluidLock(false);

		storage.tickContainers(1, false);

		assertTrue(inventory.getStackInSlot(TankContainerHandler.INPUT_SLOT).isEmpty());
		assertTrue(inventory.getStackInSlot(TankContainerHandler.INPUT_RESULT_SLOT).is(Items.BUCKET));
		assertEquals(1000, storage.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void tickContainersLeavesMatchingLockedInputUntouchedWhenItsResultIsBlocked() {
		TankStorageWrapper storage = lockedStorageWithBlockedWaterBucket();
		IItemHandlerModifiable inventory = storage.getContainerInventory();

		storage.tickContainers(0, true);

		assertTrue(storage.getTankFluidHandler().getFluidInTank(0).isEmpty());
		assertTrue(inventory.getStackInSlot(TankContainerHandler.INPUT_SLOT).is(Items.WATER_BUCKET));
	}

	@Test
	void tickContainersDoesNotStartCooldownWhenTheLockedInputResultIsBlocked() {
		TankStorageWrapper storage = lockedStorageWithBlockedWaterBucket();
		IItemHandlerModifiable inventory = storage.getContainerInventory();
		storage.tickContainers(0, true);
		inventory.setStackInSlot(TankContainerHandler.INPUT_RESULT_SLOT, ItemStack.EMPTY);

		storage.tickContainers(1, true);

		assertTrue(inventory.getStackInSlot(TankContainerHandler.INPUT_SLOT).isEmpty());
		assertTrue(inventory.getStackInSlot(TankContainerHandler.INPUT_RESULT_SLOT).is(Items.BUCKET));
		assertEquals(1000, storage.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void tickContainersWaitsWhenTheInputResultSlotIsFull() {
		TankStorageWrapper storage = storageWithBlockedInput();
		IItemHandlerModifiable inventory = storage.getContainerInventory();

		storage.tickContainers(0);

		assertTrue(storage.getTankFluidHandler().getFluidInTank(0).isEmpty());
		assertEquals(3, inventory.getStackInSlot(TankContainerHandler.INPUT_SLOT).getCount());
		assertEquals(64, inventory.getStackInSlot(TankContainerHandler.INPUT_RESULT_SLOT).getCount());
	}

	private static TankStorageWrapper lockedStorageWithBlockedWaterBucket() {
		TankStorageWrapper storage = storage();
		storage.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		storage.updateFluidLock(true);
		storage.getTankFluidHandler().drain(1000, FluidAction.EXECUTE);
		IItemHandlerModifiable inventory = storage.getContainerInventory();
		inventory.setStackInSlot(TankContainerHandler.INPUT_SLOT, new ItemStack(Items.WATER_BUCKET));
		inventory.setStackInSlot(TankContainerHandler.INPUT_RESULT_SLOT, new ItemStack(Items.STONE, 64));
		return storage;
	}

	@Test
	void tickContainersWaitsWhenTheOutputResultSlotIsFull() {
		TankStorageWrapper storage = storageWithBlockedOutput();
		IItemHandlerModifiable inventory = storage.getContainerInventory();

		storage.tickContainers(0);

		assertEquals(320, storage.getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(3, inventory.getStackInSlot(TankContainerHandler.OUTPUT_SLOT).getCount());
		assertEquals(64, inventory.getStackInSlot(TankContainerHandler.OUTPUT_RESULT_SLOT).getCount());
	}

	@Test
	void tickContainersConsumesVoidOnlyInputWithoutStoringFluid() {
		TankStorageWrapper storage = storageVoidingWater();
		IItemHandlerModifiable inventory = storage.getContainerInventory();
		inventory.setStackInSlot(TankContainerHandler.INPUT_SLOT, new ItemStack(Items.WATER_BUCKET));

		storage.tickContainers(0);

		assertTrue(inventory.getStackInSlot(TankContainerHandler.INPUT_SLOT).isEmpty());
		assertTrue(inventory.getStackInSlot(TankContainerHandler.INPUT_RESULT_SLOT).is(Items.BUCKET));
		assertTrue(storage.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@ParameterizedTest
	@CsvSource({"1, 1, 1", "20, 0, 2"})
	void tickContainersHonorsCooldownAfterVoidingAnInput(long nextTick, int remainingInputs, int emptyBuckets) {
		TankStorageWrapper storage = storageVoidingWater();
		IItemHandlerModifiable inventory = storage.getContainerInventory();
		inventory.setStackInSlot(TankContainerHandler.INPUT_SLOT, new ItemStack(Items.WATER_BUCKET));
		storage.tickContainers(0);
		inventory.setStackInSlot(TankContainerHandler.INPUT_SLOT, new ItemStack(Items.WATER_BUCKET));

		storage.tickContainers(nextTick);

		assertEquals(remainingInputs, inventory.getStackInSlot(TankContainerHandler.INPUT_SLOT).getCount());
		assertEquals(emptyBuckets, inventory.getStackInSlot(TankContainerHandler.INPUT_RESULT_SLOT).getCount());
	}

	private static TankStorageWrapper storageVoidingWater() {
		TankStorageWrapper storage = storage();
		storage.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.ADVANCED_VOID_UPGRADE.get()));
		VoidUpgradeWrapper upgrade = storage.getUpgradeHandler().getTypeWrappers(VoidUpgradeItem.TYPE).getFirst();
		upgrade.getFilterLogic().setAllowList(true);
		upgrade.getFluidFilterLogic().setFluid(0, new FluidStack(Fluids.WATER, 1));
		upgrade.setVoidType(VoidType.ALWAYS);
		return storage;
	}

	@Test
	void tickContainersResumesInputAfterResultSpaceBecomesAvailable() {
		TankStorageWrapper storage = storageWithBlockedInput();
		IItemHandlerModifiable inventory = storage.getContainerInventory();
		storage.tickContainers(0);
		inventory.setStackInSlot(TankContainerHandler.INPUT_RESULT_SLOT, ItemStack.EMPTY);

		storage.tickContainers(1);

		assertEquals(160, storage.getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(2, inventory.getStackInSlot(TankContainerHandler.INPUT_SLOT).getCount());
		assertTrue(ItemStack.matches(new ItemStack(Items.GLASS_BOTTLE), inventory.getStackInSlot(TankContainerHandler.INPUT_RESULT_SLOT)));
	}

	@Test
	void tickContainersResumesOutputAfterResultSpaceBecomesAvailable() {
		TankStorageWrapper storage = storageWithBlockedOutput();
		IItemHandlerModifiable inventory = storage.getContainerInventory();
		storage.tickContainers(0);
		inventory.setStackInSlot(TankContainerHandler.OUTPUT_RESULT_SLOT, ItemStack.EMPTY);

		storage.tickContainers(1);

		assertEquals(160, storage.getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(2, inventory.getStackInSlot(TankContainerHandler.OUTPUT_SLOT).getCount());
		assertTrue(ItemStack.matches(new ItemStack(Items.EXPERIENCE_BOTTLE), inventory.getStackInSlot(TankContainerHandler.OUTPUT_RESULT_SLOT)));
	}

	private static TankStorageWrapper storageWithBlockedInput() {
		TankStorageWrapper storage = storage();
		IItemHandlerModifiable inventory = storage.getContainerInventory();
		inventory.setStackInSlot(TankContainerHandler.INPUT_SLOT, new ItemStack(Items.EXPERIENCE_BOTTLE, 3));
		inventory.setStackInSlot(TankContainerHandler.INPUT_RESULT_SLOT, new ItemStack(Items.GLASS_BOTTLE, 64));
		return storage;
	}

	private static TankStorageWrapper storageWithBlockedOutput() {
		TankStorageWrapper storage = storage();
		IItemHandlerModifiable inventory = storage.getContainerInventory();
		inventory.setStackInSlot(TankContainerHandler.OUTPUT_SLOT, new ItemStack(Items.GLASS_BOTTLE, 3));
		inventory.setStackInSlot(TankContainerHandler.OUTPUT_RESULT_SLOT, new ItemStack(Items.STONE, 64));
		storage.getTankFluidHandler().fill(new FluidStack(ModFluids.XP_STILL.get(), 320), FluidAction.EXECUTE);
		return storage;
	}

	@ParameterizedTest
	@CsvSource({"2, 1", "21, 2"})
	void tickContainersProcessesOnlyOneContainerPerCooldown(long nextTick, int processed) {
		TankStorageWrapper storage = storage();
		IItemHandlerModifiable inventory = storage.getContainerInventory();
		inventory.setStackInSlot(0, new ItemStack(Items.EXPERIENCE_BOTTLE, 3));
		storage.tickContainers(1);

		storage.tickContainers(nextTick);

		assertEquals(160 * processed, storage.getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(3 - processed, inventory.getStackInSlot(0).getCount());
		assertEquals(processed, inventory.getStackInSlot(2).getCount());
	}

	@ParameterizedTest
	@CsvSource({"false, 0, 0", "true, 3, 7"})
	void partitionContentsRetainsContainersOnlyWithTheirOwner(boolean retainContainers, int expectedInput, int expectedOutput) {
		TankStorageWrapper storage = storage();
		storage.getContainerInventory().setStackInSlot(0, new ItemStack(Items.EXPERIENCE_BOTTLE, 3));
		storage.getContainerInventory().setStackInSlot(3, new ItemStack(Items.GLASS_BOTTLE, 7));
		TankStorageWrapper restored = storage();

		CompoundTag partition = storage.partitionContents(FluidStack.EMPTY, List.of(), retainContainers);
		restored.loadCanonicalData(partition);

		assertEquals(expectedInput, restored.getContainerInventory().getStackInSlot(0).getCount());
		assertEquals(expectedOutput, restored.getContainerInventory().getStackInSlot(3).getCount());
		assertEquals(retainContainers, partition.getCompound(StorageWrapper.CONTENTS_TAG).contains(TankStorageWrapper.CONTAINERS_TAG));
	}

	@Test
	void getCompatibilityRejectsItemsWithFluidContainers() {
		ItemStack item = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		new TankItemStorageWrapper(item).getContainerInventory().setStackInSlot(0, new ItemStack(Items.EXPERIENCE_BOTTLE, 3));
		var adapter = new TankItemLinkedStorageEndpointAdapter();
		var level = mock(ServerLevel.class);
		LinkedStorageHostDescriptor descriptor = adapter.createHostDescriptor(level, item);

		Compatibility compatibility = adapter.getCompatibility(level, item, descriptor);

		assertEquals(TankItemLinkedStorageEndpointAdapter.Compatibility.HAS_CONTENTS, compatibility);
	}

	@Test
	void removeContainerItemsReturnsAllSlotsAndClearsTheirContents() {
		TankStorageWrapper storage = storage();
		storage.getContainerInventory().setStackInSlot(0, new ItemStack(Items.EXPERIENCE_BOTTLE, 3));
		storage.getContainerInventory().setStackInSlot(3, new ItemStack(Items.GLASS_BOTTLE, 7));

		List<ItemStack> removed = storage.removeContainerItems();

		assertEquals(4, removed.size());
		assertEquals(3, removed.getFirst().getCount());
		assertEquals(7, removed.get(3).getCount());
		assertFalse(storage.hasContainerItems());
	}

	private static MockedStatic<RegistryHelper> registry() {
		MockedStatic<RegistryHelper> registry = mockStatic(RegistryHelper.class, CALLS_REAL_METHODS);
		registry.when(RegistryHelper::getRegistryAccess).thenReturn(Optional.of(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)));
		return registry;
	}

	private static TankStorageWrapper storage() {
		return new TankStorageWrapper(() -> {
		}, () -> {
		}, () -> TankTier.IRON, () -> 1, () -> RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY), () -> false) {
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
