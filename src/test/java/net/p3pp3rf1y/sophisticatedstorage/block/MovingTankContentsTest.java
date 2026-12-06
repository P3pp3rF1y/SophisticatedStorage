package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointRole;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageStackData;
import net.p3pp3rf1y.sophisticatedstorage.entity.StorageHolderBase;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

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
		ContentsFilteredFluidHandler primary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> true);

		int accepted = primary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getTankFluidHandlerSimulatesAnUnlockedSecondaryFillDespiteALockedPrimaryCarrier() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> false);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.SIMULATE);

		assertEquals(1000, accepted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getTankFluidHandlerAcceptsAnUnlockedSecondaryFillDespiteALockedPrimaryCarrier() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> false);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertEquals(1000, host.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getTankFluidHandlerObservesASecondaryEndpointBecomingLocked() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		AtomicBoolean locked = new AtomicBoolean(false);
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), locked::get);
		locked.set(true);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getTankFluidHandlerAllowsMatchingFluidThroughALockedSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> true);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertEquals(2000, host.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getTankFluidHandlerRejectsDifferentFluidThroughALockedSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> true);

		int accepted = secondary.fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertSame(Fluids.WATER, host.getTankFluidHandler().getFluidInTank(0).getFluid());
		assertEquals(1000, host.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getTankFluidHandlerAllowsDrainingThroughALockedSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 2000), FluidAction.EXECUTE);
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> true);

		FluidStack drained = secondary.drain(2000, FluidAction.EXECUTE);

		assertSame(Fluids.WATER, drained.getFluid());
		assertEquals(2000, drained.getAmount());
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getTankFluidHandlerRejectsAnEmptyLockedSecondaryFillAfterDraining() {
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
		ContentsFilteredFluidHandler primary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), locked::get);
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
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), locked::get);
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
