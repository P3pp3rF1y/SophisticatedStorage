package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageFluidHandler;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.inventory.ContainerContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointRole;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedstorage.entity.StorageHolderBase;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MovingTankContentsTest {
	private MockedStatic<RegistryHelper> registryMock;

	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageLinkedCapabilitiesTest.bootstrapMinecraft();
		Fluids.WATER.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		Fluids.LAVA.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		for (Item item : List.of(ModBlocks.GOLD_TANK_ITEM.get(), ModItems.STACK_UPGRADE_TIER_1.get(), Items.BUCKET, Items.WATER_BUCKET, Items.AIR, Items.STONE,
				ModBlocks.CHEST_ITEM.get())) {
			item.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		}
	}

	@AfterAll
	static void clearConfig() {
		StorageLinkedCapabilitiesTest.clearConfig();
	}

	@BeforeEach
	void mockRegistryAccess() {
		RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
		registryMock = mockStatic(RegistryHelper.class, CALLS_REAL_METHODS);
		registryMock.when(RegistryHelper::getRegistryAccess).thenReturn(Optional.of(registries));
	}

	@AfterEach
	void closeRegistryMock() {
		registryMock.close();
	}

	@Test
	void sliceRetainsBottomUpgradesContainersAndIdentity() {
		ItemStack original = fullUpgradedTank(5);

		ItemStack bottom = MovingTankContents.slice(original, 0, 1);

		assertEquals(64000, amount(bottom));
		assertEquals(original.get(ModDataComponents.TANK_UPGRADES), bottom.get(ModDataComponents.TANK_UPGRADES));
		assertEquals(original.get(ModDataComponents.TANK_CONTAINERS), bottom.get(ModDataComponents.TANK_CONTAINERS));
		assertEquals(original.get(ModCoreDataComponents.STORAGE_UUID), bottom.get(ModCoreDataComponents.STORAGE_UUID));
	}

	@Test
	void sliceClampsAMiddleRunToItsUnupgradedCapacity() {
		ItemStack original = fullUpgradedTank(5);

		ItemStack middle = MovingTankContents.slice(original, 1, 2);

		assertEquals(2, middle.get(ModDataComponents.TANK_HEIGHT));
		assertEquals(64000, amount(middle));
		assertFalse(middle.has(ModDataComponents.TANK_UPGRADES));
		assertFalse(middle.has(ModDataComponents.TANK_CONTAINERS));
		assertNotEquals(original.get(ModCoreDataComponents.STORAGE_UUID), middle.get(ModCoreDataComponents.STORAGE_UUID));
	}

	@Test
	void sliceClampsTheTopRunToItsUnupgradedCapacity() {
		ItemStack original = fullUpgradedTank(5);

		ItemStack top = MovingTankContents.slice(original, 3, 2);

		assertEquals(2, top.get(ModDataComponents.TANK_HEIGHT));
		assertEquals(64000, amount(top));
		assertFalse(top.has(ModDataComponents.TANK_UPGRADES));
		assertFalse(top.has(ModDataComponents.TANK_CONTAINERS));
	}

	@Test
	void sliceLeavesTheSourceComponentsUnchanged() {
		ItemStack original = fullUpgradedTank(5);
		ItemStack unchanged = original.copy();

		MovingTankContents.slice(original, 1, 2);

		assertTrue(ItemStack.isSameItemSameComponents(unchanged, original));
	}

	@Test
	void sliceKeepsTheOriginalBottomAsTheUpgradedSingletonOwner() {
		ItemStack original = fullUpgradedTank(3);

		ItemStack bottom = MovingTankContents.slice(original, 0, 1);

		assertEquals(1, bottom.get(ModDataComponents.TANK_HEIGHT));
		assertEquals(64000, amount(bottom));
		assertEquals(Component.literal("Distinct fluid"), bottom.get(ModCoreDataComponents.FLUID_CONTENTS).copy().get(DataComponents.CUSTOM_NAME));
		assertEquals(original.get(ModDataComponents.TANK_UPGRADES), bottom.get(ModDataComponents.TANK_UPGRADES));
		assertEquals(original.get(ModDataComponents.TANK_CONTAINERS), bottom.get(ModDataComponents.TANK_CONTAINERS));
		assertEquals(original.get(ModCoreDataComponents.STORAGE_UUID), bottom.get(ModCoreDataComponents.STORAGE_UUID));
	}

	@Test
	void sliceMakesTheMiddleSingletonIndependentOfTheOriginalOwner() {
		ItemStack original = fullUpgradedTank(3);

		ItemStack middle = MovingTankContents.slice(original, 1, 1);

		assertEquals(1, middle.get(ModDataComponents.TANK_HEIGHT));
		assertEquals(32000, amount(middle));
		assertEquals(Component.literal("Distinct fluid"), middle.get(ModCoreDataComponents.FLUID_CONTENTS).copy().get(DataComponents.CUSTOM_NAME));
		assertFalse(middle.has(ModDataComponents.TANK_UPGRADES));
		assertFalse(middle.has(ModDataComponents.TANK_CONTAINERS));
		assertNotEquals(original.get(ModCoreDataComponents.STORAGE_UUID), middle.get(ModCoreDataComponents.STORAGE_UUID));
	}

	@Test
	void sliceMakesTheTopSingletonIndependentOfTheOriginalOwner() {
		ItemStack original = fullUpgradedTank(3);

		ItemStack top = MovingTankContents.slice(original, 2, 1);

		assertEquals(1, top.get(ModDataComponents.TANK_HEIGHT));
		assertEquals(32000, amount(top));
		assertEquals(Component.literal("Distinct fluid"), top.get(ModCoreDataComponents.FLUID_CONTENTS).copy().get(DataComponents.CUSTOM_NAME));
		assertFalse(top.has(ModDataComponents.TANK_UPGRADES));
		assertFalse(top.has(ModDataComponents.TANK_CONTAINERS));
	}

	@Test
	void sliceAssignsDifferentIdentitiesToIndependentFragments() {
		ItemStack original = fullUpgradedTank(3);

		ItemStack middle = MovingTankContents.slice(original, 1, 1);
		ItemStack top = MovingTankContents.slice(original, 2, 1);

		assertNotEquals(middle.get(ModCoreDataComponents.STORAGE_UUID), top.get(ModCoreDataComponents.STORAGE_UUID));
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

		assertTrue(ItemStack.isSameItemSameComponents(original, intact));
		assertNotSame(original, intact);
	}

	@ParameterizedTest
	@EnumSource(TankFluidTagFixture.Mode.class)
	void sliceRespectsFluidHolderTagsWithoutMovingTheBottomOwnersComponents(TankFluidTagFixture.Mode mode) throws ReflectiveOperationException {
		try (TankFluidTagFixture ignored = TankFluidTagFixture.withTags(Fluids.WATER, mode)) {
			ItemStack original = upgradedTank(3);
			FluidStack contents = new FluidStack(Fluids.WATER, 20000);
			Component name = Component.literal("Distinct fluid");
			contents.set(DataComponents.CUSTOM_NAME, name);
			original.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(contents));
			LinkedStorageEndpointData endpoint = new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID());
			original.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, endpoint);
			original.set(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT, true);
			ItemStack unchanged = original.copy();

			ItemStack bottom = MovingTankContents.slice(original, 0, 1);
			ItemStack top = MovingTankContents.slice(original, 2, 1);

			boolean lighterThanAir = mode == TankFluidTagFixture.Mode.LIGHTER_THAN_AIR;
			assertEquals(lighterThanAir ? 0 : 20000, amount(bottom));
			assertEquals(lighterThanAir ? 20000 : 0, amount(top));
			assertEquals(name, (lighterThanAir ? top : bottom).get(ModCoreDataComponents.FLUID_CONTENTS).copy().get(DataComponents.CUSTOM_NAME));
			ItemStack localBottom = bottom.copy();
			localBottom.remove(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT);
			localBottom.remove(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT);
			assertEquals(64000, new TankItemStorageWrapper(localBottom).getCapacity());
			assertEquals(32000, new TankItemStorageWrapper(top).getCapacity());
			assertEquals(original.get(ModDataComponents.TANK_UPGRADES), bottom.get(ModDataComponents.TANK_UPGRADES));
			assertEquals(original.get(ModDataComponents.TANK_CONTAINERS), bottom.get(ModDataComponents.TANK_CONTAINERS));
			assertEquals(original.get(ModCoreDataComponents.STORAGE_UUID), bottom.get(ModCoreDataComponents.STORAGE_UUID));
			assertNotEquals(original.get(ModCoreDataComponents.STORAGE_UUID), top.get(ModCoreDataComponents.STORAGE_UUID));
			assertEquals(endpoint, bottom.get(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT));
			assertTrue(bottom.getOrDefault(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT, false));
			assertFalse(top.has(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT));
			assertFalse(top.has(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT));
			assertFalse(top.has(ModDataComponents.TANK_UPGRADES));
			assertTrue(ItemStack.isSameItemSameComponents(unchanged, original));
		}
	}

	@Test
	void sliceRejectsARunOutsideTheColumnWithoutChangingItsSource() {
		ItemStack original = waterTank(3, 1000);
		ItemStack unchanged = original.copy();

		assertThrows(IllegalArgumentException.class, () -> MovingTankContents.slice(original, 2, 2));

		assertTrue(ItemStack.isSameItemSameComponents(unchanged, original));
	}

	@Test
	void slicePreservesIntactOverCapacityContents() {
		ItemStack original = waterTank(3, 106000);

		ItemStack intact = MovingTankContents.slice(original, 0, 3);

		assertTrue(ItemStack.isSameItemSameComponents(original, intact));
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

		int accepted = insert(wrapper.getTankFluidHandler(), Fluids.WATER, 1000, false);

		assertEquals(1000, accepted);
		assertEquals(before, changes.get());
		assertTrue(ItemStack.isSameItemSameComponents(unchanged, stack));
	}

	@Test
	void saveNotifiesTheMovingOwnerAndPersistsAnExecutedFill() {
		ItemStack stack = tank(1);
		AtomicInteger changes = new AtomicInteger();
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(stack, changes::incrementAndGet);
		wrapper.getContentsUuid();
		wrapper.getTankFluidHandler();
		int before = changes.get();

		int accepted = insert(wrapper.getTankFluidHandler(), Fluids.WATER, 1000, true);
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

		wrapper.getContainerInventory().set(3, ItemResource.of(new ItemStack(Items.WATER_BUCKET)), 1);
		TankItemStorageWrapper reloaded = new TankItemStorageWrapper(stack.copy());

		assertTrue(changes.get() > before);
		assertEquals(Items.WATER_BUCKET, reloaded.getContainerInventory().getResource(3).toStack(1).getItem());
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
		snapshot.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, endpoint);
		snapshot.set(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT, true);
		ItemStack unchanged = snapshot.copy();

		rendered.restoreMovingRenderStack(snapshot, null);

		assertEquals(64000, rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(64000, rendered.getRenderCapacity());
		assertEquals(1, rendered.getHeight());
		assertTrue(rendered.getStorageWrapper().getLinkedStorageEndpoint().isEmpty());
		assertEquals(192000, shared.getTankFluidHandler().getFluidInTank(0).getAmount());
		assertTrue(ItemStack.isSameItemSameComponents(unchanged, snapshot));
	}

	@Test
	void restoreMovingRenderStackUsesProjectedCapacityInsteadOfThePhysicalTankCapacity() {
		TankBlockEntity rendered = renderedTank();
		ItemStack snapshot = waterTank(1, 1000);
		snapshot.set(ModDataComponents.TANK_RENDER_CAPACITY, 64000);
		ItemStack unchanged = snapshot.copy();

		rendered.restoreMovingRenderStack(snapshot, null);

		assertEquals(64000, rendered.getRenderCapacity());
		assertEquals(32000, rendered.getStorageWrapper().getCapacity());
		assertEquals(1000, rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		assertTrue(ItemStack.isSameItemSameComponents(unchanged, snapshot));
	}

	@Test
	void restoreMovingRenderStackResetsProjectedCapacityWhenTheNextSnapshotHasNoOverride() {
		TankBlockEntity rendered = renderedTank();
		rendered.restoreMovingRenderStack(projectedTank(1000), null);
		ItemStack snapshot = waterTank(1, 1000);

		rendered.restoreMovingRenderStack(snapshot, null);

		assertEquals(32000, rendered.getRenderCapacity());
		assertEquals(32000, rendered.getStorageWrapper().getCapacity());
	}

	@Test
	void restoreMovingRenderStackRefreshesAnIncreasedFluidAmount() {
		TankBlockEntity rendered = renderedTank();
		ItemStack previous = projectedTank(1000);
		rendered.restoreMovingRenderStack(previous, null);
		ItemStack snapshot = projectedTank(2000);
		snapshot.set(ModCoreDataComponents.STORAGE_UUID, previous.get(ModCoreDataComponents.STORAGE_UUID));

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
		// The first save consumes the render flag that is initially set on this target.
		rendered.saveAdditional(TagValueOutput.createWithContext(ProblemReporter.DISCARDING, rendered.getLevel().registryAccess()));
		TagValueOutput before = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, rendered.getLevel().registryAccess());
		rendered.saveAdditional(before);
		int capacity = rendered.getRenderCapacity();

		assertDoesNotThrow(() -> rendered.restoreMovingRenderStack(invalid, null));

		TagValueOutput after = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, rendered.getLevel().registryAccess());
		rendered.saveAdditional(after);
		assertEquals(before.buildResult(), after.buildResult());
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
		assertEquals(Items.BUCKET, rendered.getStorageWrapper().getContainerInventory().getResource(1).getItem());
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
		snapshot.set(ModCoreDataComponents.STORAGE_UUID, previous.get(ModCoreDataComponents.STORAGE_UUID));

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
		snapshot.set(ModCoreDataComponents.STORAGE_UUID, previous.get(ModCoreDataComponents.STORAGE_UUID));

		rendered.restoreMovingRenderStack(snapshot, null);

		assertTrue(rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).isEmpty());
		assertEquals(64000, rendered.getRenderCapacity());
	}

	@Test
	void getTankFluidHandlerRejectsAnEmptyFillThroughALockedPrimaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		ContentsFilteredFluidHandler primary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> true);

		int inserted = insert(primary, Fluids.WATER, 1000, true);

		assertEquals(0, inserted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getTankFluidHandlerSimulatesAnUnlockedSecondaryFillDespiteALockedPrimaryCarrier() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> false);

		int inserted = insert(secondary, Fluids.WATER, 1000, false);

		assertEquals(1000, inserted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getTankFluidHandlerAcceptsAnUnlockedSecondaryFillDespiteALockedPrimaryCarrier() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> false);

		int inserted = insert(secondary, Fluids.WATER, 1000, true);

		assertEquals(1000, inserted);
		assertEquals(1000, host.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getTankFluidHandlerObservesASecondaryEndpointBecomingLocked() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		AtomicBoolean locked = new AtomicBoolean(false);
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), locked::get);
		locked.set(true);

		int inserted = insert(secondary, Fluids.WATER, 1000, true);

		assertEquals(0, inserted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getTankFluidHandlerAllowsMatchingFluidThroughALockedSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		insert(host.getTankFluidHandler(), Fluids.WATER, 1000, true);
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> true);

		int inserted = insert(secondary, Fluids.WATER, 1000, true);

		assertEquals(1000, inserted);
		assertEquals(2000, host.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getTankFluidHandlerRejectsDifferentFluidThroughALockedSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		insert(host.getTankFluidHandler(), Fluids.WATER, 1000, true);
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> true);

		int inserted = insert(secondary, Fluids.LAVA, 1000, true);

		assertEquals(0, inserted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).is(Fluids.WATER));
		assertEquals(1000, host.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getTankFluidHandlerAllowsDrainingThroughALockedSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		insert(host.getTankFluidHandler(), Fluids.WATER, 2000, true);
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> true);

		int extracted = extract(secondary, Fluids.WATER, 2000, true);

		assertEquals(2000, extracted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getTankFluidHandlerRejectsAnEmptyLockedSecondaryFillAfterDraining() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), () -> true);
		insert(host.getTankFluidHandler(), Fluids.WATER, 1000, true);
		extract(secondary, Fluids.WATER, 1000, true);

		int inserted = insert(secondary, Fluids.WATER, 1000, true);

		assertEquals(0, inserted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getTankFluidHandlerObservesThePrimaryEndpointBecomingUnlocked() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		AtomicBoolean locked = new AtomicBoolean(true);
		ContentsFilteredFluidHandler primary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), locked::get);
		locked.set(false);

		int inserted = insert(primary, Fluids.LAVA, 1000, true);

		assertEquals(1000, inserted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).is(Fluids.LAVA));
	}

	@Test
	void getTankFluidHandlerAllowsNewFluidAfterDrainingAndUnlockingTheSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		insert(host.getTankFluidHandler(), Fluids.LAVA, 1000, true);
		AtomicBoolean locked = new AtomicBoolean(true);
		ContentsFilteredFluidHandler secondary = new ContentsFilteredFluidHandler(host.getTankFluidHandler(), locked::get);
		extract(secondary, Fluids.LAVA, 1000, true);
		locked.set(false);

		int inserted = insert(secondary, Fluids.WATER, 1000, true);

		assertEquals(1000, inserted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).is(Fluids.WATER));
	}

	private static int insert(IStorageFluidHandler handler, Fluid fluid, int amount, boolean commit) {
		try (Transaction tx = Transaction.openRoot()) {
			int inserted = handler.insert(0, FluidResource.of(fluid), amount, tx, true);
			if (commit) {
				tx.commit();
			}
			return inserted;
		}
	}

	private static int extract(IStorageFluidHandler handler, Fluid fluid, int amount, boolean commit) {
		try (Transaction tx = Transaction.openRoot()) {
			int extracted = handler.extract(0, FluidResource.of(fluid), amount, tx, true);
			if (commit) {
				tx.commit();
			}
			return extracted;
		}
	}

	private static ItemStack tank(int height) {
		ItemStack stack = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
		stack.set(ModDataComponents.TANK_HEIGHT, height);
		stack.set(ModCoreDataComponents.STORAGE_UUID, UUID.randomUUID());
		stack.set(ModDataComponents.TANK_CONTAINERS, ItemContainerContents.fromItems(List.of(ItemStack.EMPTY, new ItemStack(Items.BUCKET))));
		return stack;
	}

	private static ItemStack upgradedTank(int height) {
		ItemStack stack = tank(height);
		stack.set(ModDataComponents.TANK_UPGRADES, ItemContainerContents.fromItems(List.of(new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()))));
		return stack;
	}

	private static ItemStack fullUpgradedTank(int height) {
		ItemStack stack = upgradedTank(height);
		int capacity = new TankItemStorageWrapper(stack).getCapacity();
		FluidStack fluid = new FluidStack(Fluids.WATER, capacity);
		fluid.set(DataComponents.CUSTOM_NAME, Component.literal("Distinct fluid"));
		stack.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(fluid));
		return stack;
	}

	private static ItemStack waterTank(int height, int amount) {
		ItemStack stack = tank(height);
		stack.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(new FluidStack(Fluids.WATER, amount)));
		return stack;
	}

	private static TankBlockEntity renderedTank() {
		Level level = mock(Level.class);
		when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
		TankBlockEntity rendered = new TankBlockEntity(BlockPos.ZERO, ModBlocks.GOLD_TANK.get().defaultBlockState());
		rendered.setLevel(level);
		return rendered;
	}

	private static ItemStack projectedTank(int amount) {
		ItemStack snapshot = upgradedTank(1);
		snapshot.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(new FluidStack(Fluids.WATER, amount)));
		snapshot.set(ModDataComponents.TANK_RENDER_CAPACITY, 64000);
		return snapshot;
	}

	private static TankLinkedStorageHostWrapper linkedHostWithLockedPrimaryCarrier() {
		ILinkedStorageContents contents = mock(ILinkedStorageContents.class);
		when(contents.contents()).thenReturn(new ContainerContents());
		when(contents.groupId()).thenReturn(UUID.randomUUID());
		return TankLinkedStorageHostWrapper.create(contents, TankLinkedStorageHostWrapper.carrier(TankTier.GOLD, 1, Component.literal("Primary"), true));
	}

	private static int amount(ItemStack stack) {
		return stack.getOrDefault(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.EMPTY).getAmount();
	}
}
