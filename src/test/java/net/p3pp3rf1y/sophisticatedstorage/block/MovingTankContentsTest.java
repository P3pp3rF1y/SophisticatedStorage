package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageSavedData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointRole;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupManager;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupsSavedData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageStackData;
import net.p3pp3rf1y.sophisticatedstorage.entity.StorageHolderBase;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import net.p3pp3rf1y.sophisticatedstorage.item.TankBlockItem;
import net.p3pp3rf1y.sophisticatedstorage.settings.FluidMemorySettingsCategory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MovingTankContentsTest {
	@BeforeAll
	static void bootstrap() {
		StorageTankTestBootstrap.bootstrapMinecraft();
		TankLightingTest.initializeVanillaFluidTypes();
	}

	@AfterAll
	static void clearConfig() {
		StorageTankTestBootstrap.clearConfig();
	}

	@Test
	void sliceRetainsBottomUpgradesContainersAndIdentity() {
		ItemStack original = fullUpgradedTank(5);

		ItemStack bottom = MovingTankContents.slice(original, 0, 1);

		assertEquals(64000, amount(bottom));
		assertEquals(original.getTag().getCompound("tankUpgrades"), bottom.getTag().getCompound("tankUpgrades"));
		assertEquals(original.getTag().getCompound("tankContainers"), bottom.getTag().getCompound("tankContainers"));
		assertEquals(original.getTag().getUUID(StorageWrapper.UUID_TAG), bottom.getTag().getUUID(StorageWrapper.UUID_TAG));
	}

	@Test
	void sliceClampsAMiddleRunToItsUnupgradedCapacity() {
		ItemStack original = fullUpgradedTank(5);

		ItemStack middle = MovingTankContents.slice(original, 1, 2);

		assertEquals(2, TankItemContents.height(middle));
		assertEquals(64000, amount(middle));
		assertFalse(middle.getTag().contains("tankUpgrades"));
		assertFalse(middle.getTag().contains("tankContainers"));
		assertNotEquals(original.getTag().getUUID(StorageWrapper.UUID_TAG), middle.getTag().getUUID(StorageWrapper.UUID_TAG));
	}

	@Test
	void sliceClampsTheTopRunToItsUnupgradedCapacity() {
		ItemStack original = fullUpgradedTank(5);

		ItemStack top = MovingTankContents.slice(original, 3, 2);

		assertEquals(2, TankItemContents.height(top));
		assertEquals(64000, amount(top));
		assertFalse(top.getTag().contains("tankUpgrades"));
		assertFalse(top.getTag().contains("tankContainers"));
	}

	@Test
	void sliceLeavesTheSourceComponentsUnchanged() {
		ItemStack original = fullUpgradedTank(5);
		ItemStack unchanged = original.copy();

		MovingTankContents.slice(original, 1, 2);

		assertTrue(ItemStack.isSameItemSameTags(unchanged, original));
	}

	@Test
	void sliceKeepsTheOriginalBottomAsTheUpgradedSingletonOwner() {
		ItemStack original = fullUpgradedTank(3);

		ItemStack bottom = MovingTankContents.slice(original, 0, 1);

		assertEquals(1, TankItemContents.height(bottom));
		assertEquals(64000, amount(bottom));
		assertEquals("Distinct fluid", fluid(bottom).getTag().getString("name"));
		assertEquals(original.getTag().getCompound("tankUpgrades"), bottom.getTag().getCompound("tankUpgrades"));
		assertEquals(original.getTag().getCompound("tankContainers"), bottom.getTag().getCompound("tankContainers"));
		assertEquals(original.getTag().getUUID(StorageWrapper.UUID_TAG), bottom.getTag().getUUID(StorageWrapper.UUID_TAG));
	}

	@Test
	void sliceMakesTheMiddleSingletonIndependentOfTheOriginalOwner() {
		ItemStack original = fullUpgradedTank(3);

		ItemStack middle = MovingTankContents.slice(original, 1, 1);

		assertEquals(1, TankItemContents.height(middle));
		assertEquals(32000, amount(middle));
		assertEquals("Distinct fluid", fluid(middle).getTag().getString("name"));
		assertFalse(middle.getTag().contains("tankUpgrades"));
		assertFalse(middle.getTag().contains("tankContainers"));
		assertNotEquals(original.getTag().getUUID(StorageWrapper.UUID_TAG), middle.getTag().getUUID(StorageWrapper.UUID_TAG));
	}

	@Test
	void sliceMakesTheTopSingletonIndependentOfTheOriginalOwner() {
		ItemStack original = fullUpgradedTank(3);

		ItemStack top = MovingTankContents.slice(original, 2, 1);

		assertEquals(1, TankItemContents.height(top));
		assertEquals(32000, amount(top));
		assertEquals("Distinct fluid", fluid(top).getTag().getString("name"));
		assertFalse(top.getTag().contains("tankUpgrades"));
		assertFalse(top.getTag().contains("tankContainers"));
	}

	@Test
	void sliceAssignsDifferentIdentitiesToIndependentFragments() {
		ItemStack original = fullUpgradedTank(3);

		ItemStack middle = MovingTankContents.slice(original, 1, 1);
		ItemStack top = MovingTankContents.slice(original, 2, 1);

		assertNotEquals(middle.getTag().getUUID(StorageWrapper.UUID_TAG), top.getTag().getUUID(StorageWrapper.UUID_TAG));
	}

	@Test
	void sliceKeepsLowFillInTheBottomSegment() {
		ItemStack original = waterTank(3, 1000);

		ItemStack bottom = MovingTankContents.slice(original, 0, 1);

		assertEquals(1000, amount(bottom));
	}

	@Test
	void sliceLeavesTheUpperRunEmptyWhenFluidOnlyOccupiesTheBottom() {
		ItemStack original = waterTank(3, 1000);

		ItemStack upper = MovingTankContents.slice(original, 1, 2);

		assertEquals(0, amount(upper));
	}

	@Test
	void slicePreservesAllComponentsOfAnIntactMove() {
		ItemStack original = waterTank(3, 1000);

		ItemStack intact = MovingTankContents.slice(original, 0, 3);

		assertTrue(ItemStack.isSameItemSameTags(original, intact));
		assertNotSame(original, intact);
	}

	@Test
	void sliceRejectsARunOutsideTheColumnWithoutChangingItsSource() {
		ItemStack original = waterTank(3, 1000);
		ItemStack unchanged = original.copy();

		assertThrows(IllegalArgumentException.class, () -> MovingTankContents.slice(original, 2, 2));

		assertTrue(ItemStack.isSameItemSameTags(unchanged, original));
	}

	@Test
	void slicePreservesIntactOverCapacityContents() {
		ItemStack original = waterTank(3, 106000);

		ItemStack intact = MovingTankContents.slice(original, 0, 3);

		assertTrue(ItemStack.isSameItemSameTags(original, intact));
		assertEquals(106000, amount(intact));
	}

	@Test
	void sliceClampsTheBottomOfAnOverCapacityColumn() {
		ItemStack original = waterTank(3, 106000);

		ItemStack bottom = MovingTankContents.slice(original, 0, 1);

		assertEquals(32000, amount(bottom));
	}

	@Test
	void sliceClampsTheUpperRunOfAnOverCapacityColumn() {
		ItemStack original = waterTank(3, 106000);

		ItemStack upper = MovingTankContents.slice(original, 1, 2);

		assertEquals(64000, amount(upper));
	}

	@Test
	void saveDoesNotNotifyTheMovingOwnerForASimulatedFill() {
		ItemStack stack = tank(1);
		AtomicInteger changes = new AtomicInteger();
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(stack, changes::incrementAndGet);
		wrapper.getContentsUuid();
		wrapper.getTankFluidHandler();
		int before = changes.get();
		ItemStack unchanged = stack.copy();

		int accepted = wrapper.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.SIMULATE);

		assertEquals(1000, accepted);
		assertEquals(before, changes.get());
		assertTrue(ItemStack.isSameItemSameTags(unchanged, stack));
	}

	@Test
	void saveNotifiesTheMovingOwnerAndPersistsAnExecutedFill() {
		ItemStack stack = tank(1);
		AtomicInteger changes = new AtomicInteger();
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(stack, changes::incrementAndGet);
		wrapper.getContentsUuid();
		wrapper.getTankFluidHandler();
		int before = changes.get();

		int accepted = wrapper.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		TankItemStorageWrapper reloaded = new TankItemStorageWrapper(stack.copy());

		assertEquals(1000, accepted);
		assertTrue(changes.get() > before);
		assertEquals(1000, reloaded.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void saveNotifiesTheMovingOwnerAndPersistsAContainerChange() {
		ItemStack stack = tank(1);
		AtomicInteger changes = new AtomicInteger();
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(stack, changes::incrementAndGet);
		wrapper.getContainerInventory();
		int before = changes.get();

		wrapper.getContainerInventory().setStackInSlot(3, new ItemStack(Items.WATER_BUCKET));
		TankItemStorageWrapper reloaded = new TankItemStorageWrapper(stack.copy());

		assertTrue(changes.get() > before);
		assertEquals(Items.WATER_BUCKET, reloaded.getContainerInventory().getStackInSlot(3).getItem());
	}

	@Test
	void restoreMovingRenderStackReplacesAnOldLinkedBindingWithoutChangingSharedOrSourceContents() {
		TankBlockEntity rendered = renderedTank();
		ItemStack original = fullUpgradedTank(3);
		TankItemStorageWrapper shared = new TankItemStorageWrapper(original);
		LinkedStorageEndpointData endpoint = new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID());
		rendered.getStorageWrapper().setLinkedStorage(shared);
		rendered.getStorageWrapper().setLinkedStorageEndpoint(endpoint, LinkedStorageEndpointRole.PRIMARY);
		ItemStack snapshot = projectedTank(64000);
		LinkedStorageStackData.setEndpoint(snapshot, endpoint);
		LinkedStorageStackData.setPrimaryEndpoint(snapshot, true);
		ItemStack unchanged = snapshot.copy();

		rendered.restoreMovingRenderStack(snapshot, null);

		assertEquals(64000, rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(64000, rendered.getRenderCapacity());
		assertEquals(1, rendered.getHeight());
		assertTrue(rendered.getStorageWrapper().getLinkedStorageEndpoint().isEmpty());
		assertEquals(192000, shared.getTankFluidHandler().getFluidInTank(0).getAmount());
		assertTrue(ItemStack.isSameItemSameTags(unchanged, snapshot));
	}

	@Test
	void restoreMovingRenderStackRefreshesAnIncreasedFluidAmount() {
		TankBlockEntity rendered = renderedTank();
		ItemStack previous = projectedTank(1000);
		rendered.restoreMovingRenderStack(previous, null);
		ItemStack snapshot = projectedTank(2000);
		snapshot.getOrCreateTag().putUUID(StorageWrapper.UUID_TAG, previous.getTag().getUUID(StorageWrapper.UUID_TAG));

		rendered.restoreMovingRenderStack(snapshot, null);

		assertEquals(2000, rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(64000, rendered.getRenderCapacity());
	}

	@ParameterizedTest
	@MethodSource("invalidRenderStacks")
	void restoreMovingRenderStackIgnoresInvalidSnapshotsWithoutChangingExistingState(ItemStack invalid) {
		TankBlockEntity rendered = renderedTank();
		rendered.restoreMovingRenderStack(projectedTank(2000), new BlockPos(0, -1, 0));
		TankItemStorageWrapper shared = new TankItemStorageWrapper(fullUpgradedTank(3));
		LinkedStorageEndpointData endpoint = new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID());
		rendered.getStorageWrapper().setLinkedStorage(shared);
		rendered.getStorageWrapper().setLinkedStorageEndpoint(endpoint, LinkedStorageEndpointRole.PRIMARY);
		CompoundTag before = new CompoundTag();
		rendered.saveAdditional(before);
		int capacity = rendered.getRenderCapacity();

		assertDoesNotThrow(() -> rendered.restoreMovingRenderStack(invalid, null));

		CompoundTag after = new CompoundTag();
		rendered.saveAdditional(after);
		assertEquals(before, after);
		assertEquals(capacity, rendered.getRenderCapacity());
		assertEquals(Optional.of(endpoint), rendered.getStorageWrapper().getLinkedStorageEndpoint());
		assertEquals(192000, shared.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@ParameterizedTest
	@MethodSource("invalidRenderStacks")
	void getRenderBlockEntityDefersInvalidSnapshotsAndAppliesALaterValidSnapshot(ItemStack invalid) {
		TankBlockEntity rendered = renderedTank();
		rendered.restoreMovingRenderStack(projectedTank(1000), null);
		RenderHolder holder = mock(RenderHolder.class, CALLS_REAL_METHODS);
		doReturn(rendered).when(holder).retrieveRenderBlockEntity();
		doReturn(invalid).when(holder).getSyncedStorageStack();
		holder.requestRenderUpdate();

		assertSame(rendered, assertDoesNotThrow(holder::getRenderBlockEntity));

		assertTrue(holder.isRenderUpdatePending());
		assertEquals(1000, rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		ItemStack valid = projectedTank(2000);
		doReturn(valid).when(holder).getSyncedStorageStack();

		assertSame(rendered, holder.getRenderBlockEntity());

		assertFalse(holder.isRenderUpdatePending());
		assertEquals(2000, rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(ModItems.STACK_UPGRADE_TIER_1.get(), rendered.getStorageWrapper().getUpgradeHandler().getStackInSlot(0).getItem());
		assertEquals(Items.BUCKET, rendered.getStorageWrapper().getContainerInventory().getStackInSlot(1).getItem());
		assertEquals(64000, rendered.getRenderCapacity());
	}

	private static Stream<ItemStack> invalidRenderStacks() {
		return Stream.of(ItemStack.EMPTY, new ItemStack(Items.AIR), new ItemStack(ModBlocks.GOLD_TANK_ITEM.get(), 0), new ItemStack(Items.STONE),
				new ItemStack(ModBlocks.CHEST_ITEM.get()));
	}

	public abstract static class RenderHolder extends StorageHolderBase {
		private RenderHolder() {
			super(false);
		}

		@Override
		public abstract StorageBlockEntity retrieveRenderBlockEntity();

		@Override
		public abstract ItemStack getSyncedStorageStack();

		void requestRenderUpdate() {
			updateRenderAttributes = true;
		}

		boolean isRenderUpdatePending() {
			return updateRenderAttributes;
		}
	}

	@Test
	void restoreMovingRenderStackRefreshesADecreasedFluidAmount() {
		TankBlockEntity rendered = renderedTank();
		ItemStack previous = projectedTank(2000);
		rendered.restoreMovingRenderStack(previous, null);
		ItemStack snapshot = projectedTank(1000);
		snapshot.getOrCreateTag().putUUID(StorageWrapper.UUID_TAG, previous.getTag().getUUID(StorageWrapper.UUID_TAG));

		rendered.restoreMovingRenderStack(snapshot, null);

		assertEquals(1000, rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(64000, rendered.getRenderCapacity());
	}

	@Test
	void restoreMovingRenderStackClearsThePreviousFluidAmount() {
		TankBlockEntity rendered = renderedTank();
		ItemStack previous = projectedTank(1000);
		rendered.restoreMovingRenderStack(previous, null);
		ItemStack snapshot = projectedTank(0);
		snapshot.getOrCreateTag().putUUID(StorageWrapper.UUID_TAG, previous.getTag().getUUID(StorageWrapper.UUID_TAG));

		rendered.restoreMovingRenderStack(snapshot, null);

		assertTrue(rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).isEmpty());
		assertEquals(64000, rendered.getRenderCapacity());
	}

	@Test
	void getTankFluidHandlerRejectsAnEmptyFillThroughALockedPrimaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		IFluidHandler primary = host.getFluidAccess(() -> true, false);

		int accepted = primary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getTankFluidHandlerSimulatesAnUnlockedSecondaryFillDespiteALockedPrimaryCarrier() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		IFluidHandler secondary = host.getFluidAccess(() -> false, false);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.SIMULATE);

		assertEquals(1000, accepted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getTankFluidHandlerAcceptsAnUnlockedSecondaryFillDespiteALockedPrimaryCarrier() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		IFluidHandler secondary = host.getFluidAccess(() -> false, false);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertEquals(1000, host.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getTankFluidHandlerObservesASecondaryEndpointBecomingLocked() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		AtomicBoolean locked = new AtomicBoolean(false);
		IFluidHandler secondary = host.getFluidAccess(locked::get, false);
		locked.set(true);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getTankFluidHandlerAllowsMatchingFluidThroughALockedSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		IFluidHandler secondary = host.getFluidAccess(() -> true, false);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertEquals(2000, host.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getTankFluidHandlerRejectsDifferentFluidThroughALockedSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		IFluidHandler secondary = host.getFluidAccess(() -> true, false);

		int accepted = secondary.fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertSame(Fluids.WATER, host.getTankFluidHandler().getFluidInTank(0).getFluid());
		assertEquals(1000, host.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getTankFluidHandlerAllowsDrainingThroughALockedSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 2000), FluidAction.EXECUTE);
		IFluidHandler secondary = host.getFluidAccess(() -> true, false);

		FluidStack drained = secondary.drain(2000, FluidAction.EXECUTE);

		assertSame(Fluids.WATER, drained.getFluid());
		assertEquals(2000, drained.getAmount());
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getFluidAccessAcceptsAnEmptyLockedSecondaryRefillAfterDraining() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		IFluidHandler secondary = host.getFluidAccess(() -> true, false);
		FluidStack water = distinctWater();
		host.getTankFluidHandler().fill(water, FluidAction.EXECUTE);
		host.updateFluidLock(true);
		secondary.drain(1000, FluidAction.EXECUTE);

		int accepted = secondary.fill(water, FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertTrue(water.isFluidStackIdentical(secondary.getFluidInTank(0)));
	}

	@Test
	void contentsFilterWithoutMemoryRejectsAnEmptyLockedSecondaryFillAfterDraining() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> true);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		host.getTankFluidHandler().fill(water, FluidAction.EXECUTE);
		secondary.drain(1000, FluidAction.EXECUTE);

		int accepted = secondary.fill(water, FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getTankFluidHandlerObservesThePrimaryEndpointBecomingUnlocked() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		AtomicBoolean locked = new AtomicBoolean(true);
		IFluidHandler primary = host.getFluidAccess(locked::get, false);
		locked.set(false);

		int accepted = primary.fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertSame(Fluids.LAVA, host.getTankFluidHandler().getFluidInTank(0).getFluid());
	}

	@Test
	void getTankFluidHandlerAllowsNewFluidAfterDrainingAndUnlockingTheSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		host.getTankFluidHandler().fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE);
		AtomicBoolean locked = new AtomicBoolean(true);
		IFluidHandler secondary = host.getFluidAccess(locked::get, false);
		secondary.drain(1000, FluidAction.EXECUTE);
		locked.set(false);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertSame(Fluids.WATER, host.getTankFluidHandler().getFluidInTank(0).getFluid());
	}

	private static ItemStack tank(int height) {
		ItemStack stack = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
		TankItemContents.height(stack, height);
		stack.getOrCreateTag().putUUID(StorageWrapper.UUID_TAG, UUID.randomUUID());
		new TankItemStorageWrapper(stack).getContainerInventory().setStackInSlot(1, new ItemStack(Items.BUCKET));
		return stack;
	}

	@Test
	void mountedSnapshotRejectsAnUntaggedStackWithoutChangingTheEmptyTank() {
		ItemStack snapshot = drainedMovingSnapshot(distinctWater());
		TankItemStorageWrapper mounted = new TankItemStorageWrapper(snapshot);
		IFluidHandler access = mounted.getFluidAccess(() -> TankItemContents.flag(snapshot, "locked", false), false);

		int accepted = access.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertTrue(access.getFluidInTank(0).isEmpty());
	}

	@Test
	void mountedSnapshotAcceptsExactRememberedFluid() {
		FluidStack water = distinctWater();
		ItemStack snapshot = drainedMovingSnapshot(water);
		TankItemStorageWrapper mounted = new TankItemStorageWrapper(snapshot);
		IFluidHandler access = mounted.getFluidAccess(() -> TankItemContents.flag(snapshot, "locked", false), false);

		int accepted = access.fill(water, FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertTrue(water.isFluidStackIdentical(access.getFluidInTank(0)));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void fillAfterMovingSnapshotRestoreRequiresExactRememberedFluid(boolean exact) {
		FluidStack remembered = distinctWater();
		ItemStack snapshot = drainedMovingSnapshot(remembered);
		TankBlockEntity restored = new TankBlockEntity(BlockPos.ZERO, ModBlocks.GOLD_TANK.get().defaultBlockState());
		ServerLevel level = tankLevel(restored);
		restored.setLevel(level);
		restored.restoreMovingStack(snapshot);
		IFluidHandler automation = restored.getStorageWrapper().getFluidAccess(restored::isLocked, false);

		int accepted = automation.fill(exact ? remembered : new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(exact ? 1000 : 0, accepted);
		assertTrue(restored.isLocked());
		assertTrue(new FluidStack(remembered, 1).isFluidStackIdentical(remembered(restored)));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void replacementRestoresLockAndMemoryBeforeNotifyingTheLevel(boolean load) {
		FluidStack water = distinctWater();
		ItemStack incoming = drainedMovingSnapshot(water);
		TankBlockEntity restored = new TankBlockEntity(BlockPos.ZERO, ModBlocks.GOLD_TANK.get().defaultBlockState());
		ServerLevel level = tankLevel(restored);
		restored.setLevel(level);
		List<TankState> updates = new ArrayList<>();
		doAnswer(call -> {
			updates.add(new TankState(restored.isLocked(), remembered(restored), restored.getExternalFluidHandler(null)));
			return null;
		}).when(level).sendBlockUpdated(any(), any(), any(), anyInt());

		if (load) {
			CompoundTag replacement = new CompoundTag();
			replacement.putBoolean("locked", true);
			replacement.put(StorageBlockEntity.STORAGE_WRAPPER_TAG, TankItemContents.read(incoming));
			restored.load(replacement);
		} else {
			restored.restoreMovingStack(incoming);
		}

		assertFalse(updates.isEmpty());
		assertTrue(updates.stream().allMatch(TankState::locked));
		assertTrue(updates.stream().allMatch(state -> new FluidStack(water, 1).isFluidStackIdentical(state.memory())));
		assertTrue(updates.stream().allMatch(state -> state.capability() == null));
	}

	@Test
	void onLoadPublishesLegacyMemoryWhileCapabilityRemainsClosed() {
		FluidStack water = distinctWater();
		TankBlockEntity restored = new TankBlockEntity(BlockPos.ZERO, ModBlocks.GOLD_TANK.get().defaultBlockState());
		ItemStack legacy = tank(1);
		legacy.getOrCreateTag().put("fluidContents", water.writeToNBT(new CompoundTag()));
		CompoundTag saved = new CompoundTag();
		saved.putBoolean("locked", true);
		saved.put(StorageBlockEntity.STORAGE_WRAPPER_TAG, TankItemContents.read(legacy));
		restored.load(saved);
		ServerLevel level = tankLevel(restored);
		BlockPos controllerPos = BlockPos.ZERO.east();
		ServerChunkCache chunks = mock(ServerChunkCache.class);
		LevelChunk chunk = mock(LevelChunk.class);
		ControllerBlockEntity controller = mock(ControllerBlockEntity.class);
		when(level.isInWorldBounds(controllerPos)).thenReturn(true);
		when(level.getChunkSource()).thenReturn(chunks);
		when(chunks.getChunkNow(0, 0)).thenReturn(chunk);
		when(chunk.getBlockEntity(controllerPos, LevelChunk.EntityCreationType.IMMEDIATE)).thenReturn(controller);
		when(controller.isStorageConnected(BlockPos.ZERO)).thenReturn(true);
		List<Boolean> readyDuringControllerRegistration = new ArrayList<>();
		doAnswer(call -> {
			readyDuringControllerRegistration.add(restored.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).isPresent());
			return null;
		}).when(controller).addStorageStacksAndRegisterListeners(BlockPos.ZERO);
		List<TankState> updates = new ArrayList<>();
		doAnswer(call -> {
			updates.add(new TankState(restored.isLocked(), remembered(restored), restored.getExternalFluidHandler(null)));
			return null;
		}).when(level).sendBlockUpdated(any(), any(), any(), anyInt());

		restored.setLevel(level);
		restored.setControllerPos(controllerPos);
		assertTrue(updates.isEmpty());
		assertTrue(remembered(restored).isEmpty());
		assertNull(restored.getExternalFluidHandler(null));
		restored.onLoad();

		assertEquals(List.of(false), readyDuringControllerRegistration);
		assertFalse(updates.isEmpty());
		assertTrue(updates.stream().allMatch(TankState::locked));
		assertTrue(updates.stream().allMatch(state -> new FluidStack(water, 1).isFluidStackIdentical(state.memory())));
		assertTrue(updates.stream().allMatch(state -> state.capability() == null));
		assertNotNull(restored.getExternalFluidHandler(null));
	}

	@Test
	void setLevelPreservesReadinessWhenLevelIsUnchanged() {
		TankBlockEntity tank = new TankBlockEntity(BlockPos.ZERO, ModBlocks.GOLD_TANK.get().defaultBlockState());
		ServerLevel level = tankLevel(tank);
		tank.setLevel(level);
		assertFalse(tank.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).isPresent());
		tank.onLoad();
		LazyOptional<IFluidHandler> readyCapability = tank.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH);
		List<Boolean> presentDuringInvalidation = new ArrayList<>();
		readyCapability.addListener(ignored -> presentDuringInvalidation.add(tank.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).isPresent()));

		tank.setLevel(level);
		assertSame(readyCapability, tank.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH));
		assertTrue(readyCapability.isPresent());
		assertTrue(presentDuringInvalidation.isEmpty());
	}

	@Test
	void onChunkUnloadedClosesARetainedCapability() {
		TankBlockEntity tank = new TankBlockEntity(BlockPos.ZERO, ModBlocks.GOLD_TANK.get().defaultBlockState());
		tank.setLevel(tankLevel(tank));
		tank.onLoad();
		IFluidHandler retained = tank.getExternalFluidHandler(null);
		assertNotNull(retained);

		tank.onChunkUnloaded();

		assertNull(tank.getExternalFluidHandler(null));
		assertEquals(0, retained.fill(distinctWater(), FluidAction.EXECUTE));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void onLoadExposesTheUpperForgeCapabilityWithLegacyLockWhenBothSegmentsAreReady(boolean upperFirst) {
		FluidStack water = distinctWater();
		FluidStack changedTag = water.copy();
		changedTag.getOrCreateTag().putString("name", "Different components");
		CompoundTag saved = new CompoundTag();
		saved.putBoolean("locked", true);
		saved.put(StorageBlockEntity.STORAGE_WRAPPER_TAG, TankItemContents.read(filledMovingStack(water)));
		TankBlockEntity lower = new TankBlockEntity(BlockPos.ZERO, ModBlocks.GOLD_TANK.get().defaultBlockState());
		lower.load(saved);
		TankBlockEntity upper = new TankBlockEntity(BlockPos.ZERO.above(), lower.getBlockState());
		ServerLevel level = tankLevel(lower);
		when(level.getBlockEntity(upper.getBlockPos())).thenReturn(upper);
		when(level.getBlockState(upper.getBlockPos())).thenReturn(upper.getBlockState());
		lower.setLevel(level);
		upper.setLevel(level);
		lower.configureGroup(2);
		TankBlockEntity first = upperFirst ? upper : lower;
		TankBlockEntity second = upperFirst ? lower : upper;

		boolean presentBeforeLoad = upper.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).isPresent();
		first.onLoad();
		boolean presentAfterFirstLoad = upper.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).isPresent();
		second.onLoad();
		LazyOptional<IFluidHandler> readyCapability = upper.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH);
		IFluidHandler ready = readyCapability.orElseThrow(AssertionError::new);
		FluidStack stored = ready.getFluidInTank(0).copy();
		FluidStack drained = ready.drain(water.getAmount(), FluidAction.EXECUTE);

		assertFalse(presentBeforeLoad);
		assertFalse(presentAfterFirstLoad);
		assertTrue(readyCapability.isPresent());
		assertTrue(water.isFluidStackIdentical(stored));
		assertTrue(water.isFluidStackIdentical(drained));
		assertTrue(new FluidStack(water, 1).isFluidStackIdentical(remembered(lower)));
		assertTrue(ready.isFluidValid(0, water));
		assertFalse(ready.isFluidValid(0, changedTag));
		assertEquals(1000, ready.fill(water, FluidAction.EXECUTE));
		assertEquals(1000, lower.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void packedPlacementInstallsAllColumnRoutingBeforePublishingTheNewGroup() throws ReflectiveOperationException {
		FluidStack water = distinctWater();
		ItemStack legacy = filledMovingStack(water);
		TankItemContents.height(legacy, 2);
		TankItemContents.setFlag(legacy, "locked", true);
		TankItemContents.setFlag(legacy, "packed", true);
		TankBlockEntity bottom = new TankBlockEntity(BlockPos.ZERO, ModBlocks.GOLD_TANK.get().defaultBlockState());
		TankBlockEntity upper = new TankBlockEntity(BlockPos.ZERO.above(), bottom.getBlockState());
		ServerLevel level = tankLevel(bottom);
		bottom.setLevel(level);
		upper.setLevel(level);
		when(level.getBlockEntity(upper.getBlockPos())).thenReturn(upper);
		BlockPlaceContext context = mock(BlockPlaceContext.class);
		when(context.getLevel()).thenReturn(level);
		when(context.getClickedPos()).thenReturn(BlockPos.ZERO);
		when(context.getItemInHand()).thenReturn(legacy);
		when(context.isSecondaryUseActive()).thenReturn(true);
		when(level.isInWorldBounds(any(BlockPos.class))).thenReturn(true);
		when(level.getBlockState(any(BlockPos.class))).thenReturn(Blocks.AIR.defaultBlockState());
		when(level.isUnobstructed(eq(bottom.getBlockState()), any(BlockPos.class), any(CollisionContext.class))).thenReturn(true);
		List<ColumnState> updates = new ArrayList<>();
		doAnswer(call -> {
			FluidStack visible = upper.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).copy();
			updates.add(new ColumnState(upper.getPrimary().orElse(null), upper.isPacked(), bottom.isLocked(), visible, remembered(upper),
					upper.getExternalFluidHandler(Direction.NORTH)));
			return true;
		}).when(level).setBlock(BlockPos.ZERO, bottom.getBlockState().setValue(TankBlock.FORM, TankForm.BOTTOM), Block.UPDATE_CLIENTS);
		Method place = TankBlockItem.class.getDeclaredMethod("placeBlock", BlockPlaceContext.class, BlockState.class);
		place.setAccessible(true);

		assertEquals(true, place.invoke(legacy.getItem(), context, bottom.getBlockState()));

		assertEquals(1, updates.size());
		ColumnState observed = updates.get(0);
		assertSame(bottom, observed.primary());
		assertFalse(observed.packed());
		assertTrue(observed.locked());
		assertTrue(water.isFluidStackIdentical(observed.fluid()));
		assertTrue(new FluidStack(water, 1).isFluidStackIdentical(observed.memory()));
		assertNull(observed.capability());
	}

	private record ColumnState(TankBlockEntity primary, boolean packed, boolean locked, FluidStack fluid, FluidStack memory, IFluidHandler capability) {
	}

	@Test
	void movingEmptyLegacyLockIsWrittenAsExplicitEmptyMemory() {
		ItemStack legacy = tank(1);
		TankItemContents.setFlag(legacy, "locked", true);

		CopyingHolder holder = new CopyingHolder(legacy, mock(ServerLevel.class));

		assertTrue(holder.getSyncedStorageStack().getTag().contains("tankFluidMemory"));
		assertTrue(holder.memory().isEmpty());
		assertFalse(legacy.getTag().contains("tankFluidMemory"));
	}

	@Test
	void movingFilledLegacyLockDoesNotOverwriteExplicitEmptyMemory() {
		ItemStack legacy = filledMovingStack(distinctWater());
		TankItemContents.setFlag(legacy, "locked", true);
		legacy.getOrCreateTag().put("tankFluidMemory", new CompoundTag());

		CopyingHolder holder = new CopyingHolder(legacy, mock(ServerLevel.class));

		assertTrue(holder.getSyncedStorageStack().getTag().contains("tankFluidMemory"));
		assertTrue(holder.memory().isEmpty());
		assertTrue(distinctWater().isFluidStackIdentical(holder.getTankFluidAccess(false).getFluidInTank(0)));
	}

	@Test
	void movingUnlockedLegacyTankDoesNotLearnFromItsContents() {
		ItemStack legacy = filledMovingStack(distinctWater());

		CopyingHolder holder = new CopyingHolder(legacy, mock(ServerLevel.class));

		assertFalse(holder.getSyncedStorageStack().getTag().contains("tankFluidMemory"));
	}

	@Test
	void movingClientDoesNotSeedLegacyMemory() {
		ItemStack legacy = filledMovingStack(distinctWater());
		TankItemContents.setFlag(legacy, "locked", true);

		CopyingHolder holder = new CopyingHolder(legacy, mock(Level.class));

		assertFalse(holder.getSyncedStorageStack().getTag().contains("tankFluidMemory"));
	}

	@Test
	void unresolvedLinkedMovingSnapshotDoesNotSeedInlineMemory() {
		ItemStack legacy = filledMovingStack(distinctWater());
		LinkedStorageStackData.setEndpoint(legacy, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		TankItemContents.setFlag(legacy, "locked", true);

		try (LinkedMovingFixture fixture = new LinkedMovingFixture()) {
			CopyingHolder holder = new CopyingHolder(legacy, fixture.level);
			assertFalse(holder.getSyncedStorageStack().getTag().contains("tankFluidMemory"));
		}
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void legacyMovingLockSeedsOnServerBeforeFirstDrain(boolean attachedAtInstall) {
		FluidStack water = distinctWater();
		ItemStack legacy = filledMovingStack(water);
		TankItemContents.setFlag(legacy, "locked", true);
		CopyingHolder holder = new CopyingHolder(legacy, attachedAtInstall ? mock(ServerLevel.class) : null);
		if (!attachedAtInstall) {
			assertFalse(holder.getSyncedStorageStack().getTag().contains("tankFluidMemory"));
			holder.attach(mock(ServerLevel.class));
		}

		IFluidHandler automation = holder.getTankFluidAccess(false);
		automation.drain(1000, FluidAction.EXECUTE);

		assertFalse(legacy.getTag().contains("tankFluidMemory"));
		assertTrue(new FluidStack(water, 1).isFluidStackIdentical(holder.memory()));
		assertEquals(0, automation.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE));
		assertEquals(1000, automation.fill(water, FluidAction.SIMULATE));
	}

	@Test
	void movingUnlockClearsCopiedMemoryAndRetainedAutomationAcceptsNewFluid() {
		FluidStack water = distinctWater();
		ItemStack original = filledMovingStack(water);
		CopyingHolder holder = new CopyingHolder(original, mock(ServerLevel.class));
		IFluidHandler retained = holder.getTankFluidAccess(false);
		holder.toggleLock();
		retained.drain(1000, FluidAction.EXECUTE);
		assertTrue(new FluidStack(water, 1).isFluidStackIdentical(holder.memory()));

		holder.toggleLock();

		assertFalse(holder.isLocked());
		assertTrue(holder.memory().isEmpty());
		assertEquals(1000, retained.fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE));
		assertTrue(water.isFluidStackIdentical(fluid(original)));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void retainedMovingCapabilityResolvesAndMutatesOnlyTheReplacementCopy(boolean retainedReadsFirst) {
		FluidStack lava = new FluidStack(Fluids.LAVA, 2000);
		lava.getOrCreateTag().putString("name", "replacement");
		ItemStack replacement = filledMovingStack(lava);
		CopyingHolder holder = new CopyingHolder(filledMovingStack(distinctWater()), mock(ServerLevel.class));
		IFluidHandler retained = holder.getTankFluidAccess(false);
		TankStorageWrapper original = (TankStorageWrapper) holder.getStorageWrapper();
		holder.setStorageItem(replacement);
		IFluidHandler observed = retainedReadsFirst ? retained : holder.getTankFluidAccess(false);
		assertTrue(lava.isFluidStackIdentical(observed.getFluidInTank(0)));

		FluidStack drained = retained.drain(1000, FluidAction.EXECUTE);

		assertNotSame(original, holder.getStorageWrapper());
		assertTrue(new FluidStack(lava, 1000).isFluidStackIdentical(drained));
		assertTrue(drained.isFluidStackIdentical(holder.getTankFluidAccess(false).getFluidInTank(0)));
		assertTrue(distinctWater().isFluidStackIdentical(original.getTankFluidHandler().getFluidInTank(0)));
		assertTrue(lava.isFluidStackIdentical(fluid(replacement)));
	}

	@Test
	void linkedMovingManualTransferLearnsExactFluidAndUnlockDoesNotRelockThePeer() {
		FluidStack water = distinctWater();
		try (LinkedMovingFixture linked = new LinkedMovingFixture()) {
			CopyingHolder peer = linked.lockedEndpoint();
			CopyingHolder owner = linked.lockedEndpoint();
			IFluidHandler player = owner.getTankFluidAccess(true);
			IFluidHandler automatic = peer.getTankFluidAccess(false);
			assertEquals(1000, player.fill(water, FluidAction.SIMULATE));
			assertTrue(player.getFluidInTank(0).isEmpty());
			assertEquals(0, automatic.fill(water, FluidAction.EXECUTE));
			assertTrue(linked.memory().isEmpty());
			assertEquals(1000, player.fill(water, FluidAction.EXECUTE));
			assertTrue(new FluidStack(water, 1).isFluidStackIdentical(linked.memory()));
			assertTrue(water.isFluidStackIdentical(player.drain(1000, FluidAction.EXECUTE)));
			assertTrue(player.getFluidInTank(0).isEmpty());
			assertTrue(new FluidStack(water, 1).isFluidStackIdentical(linked.memory()));
			assertEquals(0, automatic.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE));
			assertEquals(1000, automatic.fill(water, FluidAction.EXECUTE));
			assertTrue(water.isFluidStackIdentical(automatic.drain(1000, FluidAction.EXECUTE)));

			owner.toggleLock();

			assertTrue(peer.isLocked());
			assertFalse(owner.isLocked());
			assertTrue(linked.memory().isEmpty());
			assertEquals(0, automatic.fill(water, FluidAction.EXECUTE));
			assertEquals(1000, owner.getTankFluidAccess(false).fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE));
		}
	}

	private static ItemStack filledMovingStack(FluidStack fluid) {
		ItemStack stack = tank(1);
		stack.getOrCreateTag().put("fluidContents", fluid.writeToNBT(new CompoundTag()));
		return stack;
	}

	private static final class LinkedMovingFixture implements AutoCloseable {
		private final ServerLevel level = mock(ServerLevel.class);
		private final LinkedStorageGroupManager manager = mock(LinkedStorageGroupManager.class);
		private final UUID group = UUID.randomUUID();
		private final TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		private final MockedStatic<LinkedStorageGroupsSavedData> groups = mockStatic(LinkedStorageGroupsSavedData.class);

		private LinkedMovingFixture() {
			LinkedStorageGroupsSavedData data = mock(LinkedStorageGroupsSavedData.class);
			when(data.manager()).thenReturn(manager);
			groups.when(() -> LinkedStorageGroupsSavedData.get(level)).thenReturn(data);
			when(manager.resolveVirtualHost(group)).thenReturn(Optional.of(host));
		}

		private CopyingHolder lockedEndpoint() {
			UUID id = UUID.randomUUID();
			when(manager.isEndpointMember(group, id)).thenReturn(true);
			ItemStack stack = tank(1);
			LinkedStorageStackData.setEndpoint(stack, new LinkedStorageEndpointData(group, id));
			CopyingHolder holder = new CopyingHolder(stack, level);
			holder.toggleLock();
			return holder;
		}

		private FluidStack memory() {
			return host.getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).getRemembered();
		}

		@Override
		public void close() {
			groups.close();
		}
	}

	private static final class CopyingHolder extends RenderHolder {
		private Level level;
		private ItemStack synced;

		private CopyingHolder(ItemStack stack, Level level) {
			this.level = level;
			setStorageItem(stack);
		}

		private void attach(ServerLevel newLevel) {
			level = newLevel;
			attachServerTankStorage(newLevel);
		}

		private FluidStack memory() {
			CompoundTag settings = TankItemContents.read(synced).getCompound(StorageWrapper.SETTINGS_TAG);
			return FluidMemorySettingsCategory.readIdentity(settings.getCompound(FluidMemorySettingsCategory.NAME));
		}

		@Override
		public ItemStack getSyncedStorageStack() {
			return synced;
		}

		@Override
		protected void setSyncedStorageStack(ItemStack stack) {
			synced = stack.copy();
		}

		@Override
		protected boolean isLocked(ItemStack stack) {
			return TankItemContents.flag(stack, "locked", false);
		}

		@Override
		protected void setLocked(boolean locked) {
			TankItemContents.setFlag(synced, "locked", locked);
		}

		@Override
		protected Level getLevel() {
			return level;
		}

		@Override
		protected boolean isOwnContainer(Player player) {
			throw new UnsupportedOperationException();
		}

		@Override
		protected void playSound(SoundEvent sound) {
			throw new UnsupportedOperationException();
		}

		@Override
		protected Entity getEntity() {
			throw new UnsupportedOperationException();
		}

		@Override
		protected IStorageSavedData getStorageData(UUID storageId) {
			throw new UnsupportedOperationException();
		}

		@Override
		protected Vec3 getPosition() {
			throw new UnsupportedOperationException();
		}

		@Override
		protected void sendOpenness(Entity entity) {
			throw new UnsupportedOperationException();
		}

		@Override
		public StorageBlockEntity retrieveRenderBlockEntity() {
			throw new UnsupportedOperationException();
		}

		@Override
		protected AABB getPickupBoundingBox() {
			throw new UnsupportedOperationException();
		}

		@Override
		protected void refreshRenderBlockEntity() {
			throw new UnsupportedOperationException();
		}

		@Override
		protected void openMenu(Player player) {
			throw new UnsupportedOperationException();
		}
	}

	private record TankState(boolean locked, FluidStack memory, IFluidHandler capability) {
	}

	private static FluidStack remembered(TankBlockEntity tank) {
		return tank.getStorageWrapper().getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).getRemembered();
	}

	private static ServerLevel tankLevel(TankBlockEntity tank) {
		ServerLevel level = mock(ServerLevel.class);
		when(level.hasChunkAt(any())).thenReturn(true);
		when(level.getBlockEntity(tank.getBlockPos())).thenReturn(tank);
		when(level.getBlockState(tank.getBlockPos())).thenReturn(tank.getBlockState());
		when(level.getLightEngine()).thenReturn(mock(LevelLightEngine.class));
		return level;
	}

	private static ItemStack drainedMovingSnapshot(FluidStack fluid) {
		ItemStack stack = tank(1);
		TankItemStorageWrapper moving = new TankItemStorageWrapper(stack);
		moving.getTankFluidHandler().fill(fluid, FluidAction.EXECUTE);
		TankItemContents.setFlag(stack, "locked", true);
		moving.updateFluidLock(true);
		moving.getTankFluidHandler().drain(fluid.getAmount(), FluidAction.EXECUTE);
		return MovingTankContents.snapshotContents(stack.copy(), moving);
	}

	private static FluidStack distinctWater() {
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		water.getOrCreateTag().putString("name", "Remembered water");
		return water;
	}

	private static ItemStack upgradedTank(int height) {
		ItemStack stack = tank(height);
		new TankItemStorageWrapper(stack).getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
		return stack;
	}

	private static ItemStack fullUpgradedTank(int height) {
		ItemStack stack = upgradedTank(height);
		int capacity = new TankItemStorageWrapper(stack).getCapacity();
		FluidStack fluid = new FluidStack(Fluids.WATER, capacity);
		fluid.getOrCreateTag().putString("name", "Distinct fluid");
		stack.getOrCreateTag().put("fluidContents", fluid.writeToNBT(new CompoundTag()));
		return stack;
	}

	private static ItemStack waterTank(int height, int amount) {
		ItemStack stack = tank(height);
		stack.getOrCreateTag().put("fluidContents", new FluidStack(Fluids.WATER, amount).writeToNBT(new CompoundTag()));
		return stack;
	}

	private static TankBlockEntity renderedTank() {
		Level level = mock(Level.class);
		TankBlockEntity rendered = new TankBlockEntity(BlockPos.ZERO, ModBlocks.GOLD_TANK.get().defaultBlockState());
		rendered.setLevel(level);
		return rendered;
	}

	private static ItemStack projectedTank(int amount) {
		ItemStack snapshot = upgradedTank(1);
		snapshot.getOrCreateTag().put("fluidContents", new FluidStack(Fluids.WATER, amount).writeToNBT(new CompoundTag()));
		CompoundTag renderInfo = new CompoundTag();
		renderInfo.put(MovingTankContents.RENDER_TAG, TankItemContents.read(snapshot));
		renderInfo.putInt(MovingTankContents.RENDER_CAPACITY_TAG, 64000);
		snapshot.getOrCreateTag().put(StorageWrapper.RENDER_INFO_TAG, renderInfo);
		return snapshot;
	}

	private static TankLinkedStorageHostWrapper linkedHostWithLockedPrimaryCarrier() {
		ILinkedStorageContents contents = mock(ILinkedStorageContents.class);
		when(contents.getContents()).thenReturn(new CompoundTag());
		when(contents.groupId()).thenReturn(UUID.randomUUID());
		return TankLinkedStorageHostWrapper.create(contents, TankLinkedStorageHostWrapper.carrier(TankTier.GOLD, 1, Component.literal("Primary"), true));
	}

	private static FluidStack fluid(ItemStack stack) {
		return FluidStack.loadFluidStackFromNBT(stack.getTag().getCompound("fluidContents"));
	}

	private static int amount(ItemStack stack) {
		return fluid(stack).getAmount();
	}
}
