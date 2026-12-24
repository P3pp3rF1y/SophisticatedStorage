package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.fluids.capability.IFluidHandlerItem;
import net.minecraftforge.fluids.capability.templates.FluidTank;
import net.p3pp3rf1y.sophisticatedcore.init.ModFluids;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ClientLinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageEndpointAdapter.Compatibility;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageHostFactory;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointRole;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupsSavedData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageHostDescriptor;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageHostFactories;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageStackData;
import net.p3pp3rf1y.sophisticatedcore.upgrades.pump.PumpUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedcore.upgrades.xppump.XpPumpUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedcore.util.XpHelper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import net.p3pp3rf1y.sophisticatedstorage.settings.FluidMemorySettingsCategory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TankLinkedStorageTest {
	private ServerLevel level;
	@TempDir
	Path authorityDirectory;

	@BeforeAll
	static void bootstrap() {
		StorageTankTestBootstrap.bootstrapMinecraft();
		TankLightingTest.initializeVanillaFluidTypes();
	}

	@AfterAll
	static void clearConfig() {
		StorageTankTestBootstrap.clearConfig();
	}

	@BeforeEach
	void mockLevel() {
		level = mock(ServerLevel.class);
	}

	@AfterEach
	void clearClientSnapshots() {
		ClientLinkedStorageContents.clear();
	}

	@Test
	void fillRejectsAnUntaggedStackAtALockedLinkedItem() {
		ItemStack linked = lockedLinkedItemRemembering(tagged(new FluidStack(Fluids.WATER, 1000)));
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(linked);

		assertEquals(0, capability.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.SIMULATE));
	}

	@Test
	void fillAcceptsTheExactRememberedStackAtALockedLinkedItem() {
		FluidStack exact = tagged(new FluidStack(Fluids.WATER, 1000));
		ItemStack linked = lockedLinkedItemRemembering(exact);
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(linked);

		assertEquals(1000, capability.fill(exact, FluidAction.SIMULATE));
	}

	@Test
	void retainedLinkedItemCapabilityStillRejectsAMismatchAfterLocalUnlock() {
		ItemStack linked = lockedLinkedItemRemembering(tagged(new FluidStack(Fluids.WATER, 1000)));
		IFluidHandlerItem retained = TankItemStorageWrapper.getCapability(linked);
		TankItemContents.setFlag(linked, "locked", false);

		assertEquals(0, retained.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.SIMULATE));
	}

	private static ItemStack lockedLinkedItemRemembering(FluidStack fluid) {
		HostFixture fixture = sharedHost();
		fixture.host.getTankFluidHandler().drain(50000, FluidAction.EXECUTE);
		rememberAtEndpoint(fixture.host, fluid);
		CompoundTag descriptor = new CompoundTag();
		descriptor.putString(LinkedStorageHostDescriptor.FACTORY_ID_TAG, TankLinkedStorageHostWrapper.FACTORY_ID.toString());
		descriptor.put(LinkedStorageHostDescriptor.VIRTUAL_CARRIER_TAG, fixture.host.getVirtualCarrierSnapshot().orElseThrow());
		ClientLinkedStorageContents.updateHostDescriptor(fixture.id, descriptor);
		ClientLinkedStorageContents.updateContents(fixture.id, 1, fixture.contents.getContents(), Component.literal("Shared"), 0, 2, 0);
		ItemStack linked = lockedLinkedStack(new LinkedStorageEndpointData(fixture.id, UUID.randomUUID()));
		LinkedStorageStackData.setPrimaryEndpoint(linked, true);
		return linked;
	}

	@Test
	void coldLockedViewRejectsDifferentFluidAfterSaving() {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			FluidStack exact = tagged(new FluidStack(Fluids.WATER, 1000));
			rememberAtEndpoint(fixture.host, exact);
			TankLinkedStorageHostWrapper cold = fixture.reload();

			assertEquals(0, cold.getFluidAccess(() -> true, false).fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE));
			assertSharedFluid(cold, FluidStack.EMPTY, exact);
		}
	}

	@Test
	void coldLockedViewSimulatesExactFluidWithoutFilling() {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			FluidStack exact = tagged(new FluidStack(Fluids.WATER, 1000));
			rememberAtEndpoint(fixture.host, exact);
			TankLinkedStorageHostWrapper cold = fixture.reload();

			assertEquals(1000, cold.getFluidAccess(() -> true, false).fill(exact, FluidAction.SIMULATE));
			assertSharedFluid(cold, FluidStack.EMPTY, exact);
		}
	}

	@Test
	void warmLockedViewSimulatesExactFluidAfterFreshOwnerReload() {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			FluidStack exact = tagged(new FluidStack(Fluids.WATER, 1000));
			IFluidHandler warm = fixture.host.getFluidAccess(() -> true, false);
			rememberAtEndpoint(fixture.host, exact);
			fixture.reload();

			assertEquals(1000, warm.fill(exact, FluidAction.SIMULATE));
			assertTrue(warm.getFluidInTank(0).isEmpty());
		}
	}

	@Test
	void coldUnlockedViewRejectsDifferentDataInSimulation() {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			FluidStack exact = tagged(new FluidStack(Fluids.WATER, 1000));
			rememberAtEndpoint(fixture.host, exact);
			TankLinkedStorageHostWrapper cold = fixture.reload();

			assertEquals(0, cold.getFluidAccess(() -> false, false).fill(new FluidStack(Fluids.WATER, 1000), FluidAction.SIMULATE));
			assertSharedFluid(cold, FluidStack.EMPTY, exact);
		}
	}

	@Test
	void coldRetainedLockedViewRejectsFormerMemoryImmediatelyAfterAnotherUnlocks() {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			FluidStack exact = tagged(new FluidStack(Fluids.WATER, 1000));
			rememberAtEndpoint(fixture.host, exact);
			TankLinkedStorageHostWrapper cold = fixture.reload();
			IFluidHandler retained = cold.getFluidAccess(() -> true, false);
			cold.updateFluidLock(false);

			assertEquals(0, retained.fill(exact, FluidAction.EXECUTE));
			assertSharedFluid(cold, FluidStack.EMPTY, FluidStack.EMPTY);
		}
	}

	@Test
	void coldRetainedLockedViewRejectsFormerMemoryAfterContentsRefresh() {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			FluidStack exact = tagged(new FluidStack(Fluids.WATER, 1000));
			rememberAtEndpoint(fixture.host, exact);
			TankLinkedStorageHostWrapper cold = fixture.reload();
			IFluidHandler retained = cold.getFluidAccess(() -> true, false);
			cold.updateFluidLock(false);
			cold.onLinkedStorageContentsChanged();

			assertEquals(0, retained.fill(exact, FluidAction.EXECUTE));
			assertSharedFluid(cold, FluidStack.EMPTY, FluidStack.EMPTY);
		}
	}

	@Test
	void createUsesTheNestedClientCarrierAndCanonicalFluidForItemRendering() {
		HostFixture fixture = sharedHost();
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		LinkedStorageStackData.setEndpoint(tank, new LinkedStorageEndpointData(fixture.id, UUID.randomUUID()));
		LinkedStorageStackData.setPrimaryEndpoint(tank, true);
		CompoundTag descriptor = new CompoundTag();
		descriptor.putString(LinkedStorageHostDescriptor.FACTORY_ID_TAG, TankLinkedStorageHostWrapper.FACTORY_ID.toString());
		descriptor.put(LinkedStorageHostDescriptor.VIRTUAL_CARRIER_TAG, fixture.host.getVirtualCarrierSnapshot().orElseThrow());
		ClientLinkedStorageContents.updateHostDescriptor(fixture.id, descriptor);
		ClientLinkedStorageContents.updateContents(fixture.id, 1, fixture.contents.getContents(), Component.literal("Shared"), 0, 2, 0);

		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(tank);

		assertEquals(96000, wrapper.getCapacity());
		assertEquals(50000, wrapper.getTankFluidHandler().getFluidInTank(0).getAmount());
		assertSame(Fluids.WATER, wrapper.getTankFluidHandler().getFluidInTank(0).getFluid());
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "sophisticatedstorage:storage"})
	void createKeepsClientContentsUnresolvedWithoutATankHostDescriptor(String factoryId) {
		HostFixture fixture = sharedHost();
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		LinkedStorageStackData.setEndpoint(tank, new LinkedStorageEndpointData(fixture.id, UUID.randomUUID()));
		CompoundTag descriptor = new CompoundTag();
		descriptor.putString(LinkedStorageHostDescriptor.FACTORY_ID_TAG, factoryId);
		ClientLinkedStorageContents.updateHostDescriptor(fixture.id, descriptor);
		ClientLinkedStorageContents.updateContents(fixture.id, 1, fixture.contents.getContents(), Component.literal("Shared"), 0, 2, 0);

		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(tank);

		assertEquals(TankTier.IRON.capacity(1, 1), wrapper.getCapacity());
		assertTrue(wrapper.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@ParameterizedTest
	@ValueSource(strings = {"sophisticatedstorage:storage", "sophisticatedbackpacks:backpack", "minecraft:chest"})
	void getCompatibilityRejectsOtherHostFamilies(String factoryId) {
		TankItemLinkedStorageEndpointAdapter adapter = new TankItemLinkedStorageEndpointAdapter();
		ItemStack tank = new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get());
		LinkedStorageHostDescriptor descriptor = new LinkedStorageHostDescriptor(new ResourceLocation(factoryId), new CompoundTag());

		Compatibility compatibility = adapter.getCompatibility(level, tank, descriptor);

		assertEquals(Compatibility.INCOMPATIBLE, compatibility);
	}

	@Test
	void supportsExcludesTankItemsFromTheGenericStorageAdapter() {
		ItemStack tank = new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get());

		boolean supported = new StorageItemLinkedStorageEndpointAdapter().supports(tank);

		assertFalse(supported);
	}

	@Test
	void supportsRejectsOrdinaryStorageItems() {
		ItemStack chest = new ItemStack(ModBlocks.CHEST_ITEM.get());

		boolean supported = new TankItemLinkedStorageEndpointAdapter().supports(chest);

		assertFalse(supported);
	}

	@Test
	void supportsRejectsStackedTankItems() {
		ItemStack tanks = new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get(), 64);

		boolean supported = new TankItemLinkedStorageEndpointAdapter().supports(tanks);

		assertFalse(supported);
	}

	@Test
	void createHostDescriptorRetainsThePortableHeightAndTankFactory() {
		ItemStack tank = new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get());
		TankItemContents.height(tank, 5);

		LinkedStorageHostDescriptor descriptor = new TankItemLinkedStorageEndpointAdapter().createHostDescriptor(level, tank);

		assertEquals(TankLinkedStorageHostWrapper.FACTORY_ID, descriptor.factoryId());
		assertEquals(5, descriptor.virtualCarrier().getInt("height"));
	}

	@Test
	void getCompatibilityAcceptsAnEmptyTankOfAnotherTier() {
		TankItemLinkedStorageEndpointAdapter adapter = new TankItemLinkedStorageEndpointAdapter();
		LinkedStorageHostDescriptor descriptor = adapter.createHostDescriptor(level, new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get()));
		ItemStack tank = new ItemStack(ModBlocks.TANK_ITEM.get());

		Compatibility compatibility = adapter.getCompatibility(level, tank, descriptor);

		assertEquals(Compatibility.COMPATIBLE, compatibility);
	}

	@ParameterizedTest
	@EnumSource(ContentsKind.class)
	void getCompatibilityRejectsPopulatedItems(ContentsKind kind) {
		TankItemLinkedStorageEndpointAdapter adapter = new TankItemLinkedStorageEndpointAdapter();
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		LinkedStorageHostDescriptor descriptor = adapter.createHostDescriptor(level, tank);
		populate(new TankItemStorageWrapper(tank), kind);

		Compatibility compatibility = adapter.getCompatibility(level, tank, descriptor);

		assertEquals(Compatibility.HAS_CONTENTS, compatibility);
	}

	@ParameterizedTest
	@EnumSource(ContentsKind.class)
	void getCompatibilityAcceptsItemsAfterTheirLastContentsAreRemoved(ContentsKind kind) {
		TankItemLinkedStorageEndpointAdapter adapter = new TankItemLinkedStorageEndpointAdapter();
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		LinkedStorageHostDescriptor descriptor = adapter.createHostDescriptor(level, tank);
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(tank);
		populate(wrapper, kind);
		switch (kind) {
			case FLUID -> wrapper.getTankFluidHandler().drain(1234, FluidAction.EXECUTE);
			case UPGRADE -> wrapper.getUpgradeHandler().setStackInSlot(0, ItemStack.EMPTY);
			case CONTAINER -> wrapper.getContainerInventory().setStackInSlot(0, ItemStack.EMPTY);
		}

		Compatibility compatibility = adapter.getCompatibility(level, tank, descriptor);

		assertEquals(Compatibility.COMPATIBLE, compatibility);
	}

	@Test
	void copyCanonicalContentsDoesNotAliasTheItemFluid() {
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		populate(new TankItemStorageWrapper(tank), ContentsKind.FLUID);
		CompoundTag canonical = new TankItemLinkedStorageEndpointAdapter().copyCanonicalContents(level, tank);

		canonical.getCompound(StorageWrapper.CONTENTS_TAG).remove("tankFluid");

		assertEquals(1234, new TankItemStorageWrapper(tank).getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void createReloadsPersistedItemUpgrades() {
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		populate(new TankItemStorageWrapper(tank), ContentsKind.UPGRADE);

		TankItemStorageWrapper restored = new TankItemStorageWrapper(tank);

		assertTrue(restored.getUpgradeHandler().getStackInSlot(0).is(ModItems.PUMP_UPGRADE.get()));
	}

	@Test
	void createReloadsCanonicalFluidAndGroupIdentity() {
		HostFixture fixture = sharedHost();

		TankLinkedStorageHostWrapper restored = TankLinkedStorageHostWrapper.create(fixture.contents, fixture.host.getVirtualCarrierSnapshot().orElseThrow());

		assertEquals(50000, restored.getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(Optional.of(fixture.id), restored.getContentsUuid());
	}

	@Test
	void persistedLinkedHostEnforcesExactMemoryAfterDrainingAndReloading() {
		HostFixture fixture = sharedHost();
		FluidStack remembered = new FluidStack(Fluids.WATER, 1000);
		remembered.getOrCreateTag().putString("name", "remembered water");
		fixture.host.getTankFluidHandler().drain(50000, FluidAction.EXECUTE);
		fixture.host.getTankFluidHandler().fill(remembered, FluidAction.EXECUTE);
		fixture.host.updateFluidLock(true);
		fixture.host.getTankFluidHandler().drain(1000, FluidAction.EXECUTE);

		TankLinkedStorageHostWrapper restored = TankLinkedStorageHostWrapper.create(fixture.contents, fixture.host.getVirtualCarrierSnapshot().orElseThrow());
		var access = restored.getFluidAccess(() -> false, false);

		assertEquals(0, access.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE));
		assertEquals(1000, access.fill(remembered, FluidAction.EXECUTE));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void saveKeepsCachedUpgradeExtractionAfterAFluidSave(boolean partition) {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			fixture.partitionIfRequested(partition);
			var cached = fixture.host.getUpgradeHandler();
			assertEquals(1000, fixture.host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE));

			ItemStack extracted = cached.extractItem(0, 1, false);
			TankLinkedStorageHostWrapper restored = fixture.reload();

			assertTrue(extracted.is(ModItems.PUMP_UPGRADE.get()));
			assertTrue(restored.getUpgradeHandler().getStackInSlot(0).isEmpty());
			assertTrue(new FluidStack(Fluids.WATER, 1000).isFluidStackIdentical(restored.getTankFluidHandler().getFluidInTank(0)));
		}
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void saveKeepsCachedUpgradeInsertionAfterAFluidSave(boolean partition) {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			fixture.partitionIfRequested(partition);
			var cached = fixture.host.getUpgradeHandler();
			assertEquals(1000, fixture.host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE));
			cached.extractItem(0, 1, false);

			ItemStack remainder = cached.insertItem(1, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()), false);
			TankLinkedStorageHostWrapper restored = fixture.reload();

			assertTrue(remainder.isEmpty());
			assertTrue(restored.getUpgradeHandler().getStackInSlot(0).isEmpty());
			assertTrue(restored.getUpgradeHandler().getStackInSlot(1).is(ModItems.STACK_UPGRADE_TIER_1.get()));
			assertTrue(new FluidStack(Fluids.WATER, 1000).isFluidStackIdentical(restored.getTankFluidHandler().getFluidInTank(0)));
		}
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void onLoadPublishesRememberedFluidBeforeOpeningTheCapability(boolean primary) {
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		water.getOrCreateTag().putString("name", "legacy water");
		try (TankAuthority fixture = new TankAuthority(water)) {
			var manager = fixture.authority.manager();
			LinkedStorageEndpointData endpoint = primary ? fixture.endpoint : manager.createSecondaryEndpoint(fixture.endpoint).orElseThrow();
			TankBlockEntity restored = new TankBlockEntity(BlockPos.ZERO, ModBlocks.IRON_TANK.get().defaultBlockState());
			restored.load(savedLock(endpoint, primary));
			List<FluidStack> notifications = new ArrayList<>();
			List<IFluidHandler> capabilities = new ArrayList<>();
			List<Boolean> descriptorLocks = new ArrayList<>();
			manager.subscribeToGroupChanges(endpoint.groupId(), () -> {
				notifications.add(remembered(fixture.host));
				capabilities.add(restored.getExternalFluidHandler(null));
				descriptorLocks.add(manager.getHostDescriptor(endpoint.groupId()).orElseThrow().virtualCarrier().getBoolean("locked"));
			});
			fixture.authority.setDirty(false);

			restored.setLevel(level);
			restored.setLevel(level);

			assertTrue(notifications.isEmpty());
			assertTrue(remembered(fixture.host).isEmpty());
			assertNull(restored.getExternalFluidHandler(null));
			assertFalse(fixture.authority.isDirty());

			restored.onLoad();

			assertFalse(notifications.isEmpty());
			assertTrue(notifications.stream().allMatch(new FluidStack(water, 1)::isFluidStackIdentical));
			assertTrue(capabilities.stream().allMatch(Objects::isNull));
			assertTrue(descriptorLocks.stream().allMatch(lock -> lock == primary));
			assertTrue(fixture.authority.isDirty());
			IFluidHandler fluid = restored.getExternalFluidHandler(null);
			assertNotNull(fluid);
			assertTrue(water.isFluidStackIdentical(fluid.getFluidInTank(0)));
			assertTrue(new FluidStack(water, 1).isFluidStackIdentical(remembered(fixture.reload())));
		}
	}

	@Test
	void restoreStackPublishesTheSecondaryRoleLockAndSeedForAColdHost() {
		FluidStack water = tagged(new FluidStack(Fluids.WATER, 1000));
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			var manager = fixture.authority.manager();
			LinkedStorageEndpointData primary = fixture.createGroup(water);
			LinkedStorageEndpointData secondary = manager.createSecondaryEndpoint(primary).orElseThrow();
			TankBlockEntity restored = boundTank(BlockPos.ZERO, fixture.endpoint);
			List<LinkedTankState> seen = new ArrayList<>();
			manager.subscribeToGroupChanges(primary.groupId(), () -> seen.add(linkedTankState(restored)));

			restored.restoreStack(lockedLinkedStack(secondary));

			assertEquals(1, seen.size());
			LinkedTankState observed = seen.get(0);
			assertEquals(secondary, observed.endpoint());
			assertEquals(Optional.of(LinkedStorageEndpointRole.SECONDARY), observed.role());
			assertTrue(observed.locked());
			assertTrue(water.isFluidStackIdentical(observed.fluid()));
			assertTrue(new FluidStack(water, 1).isFluidStackIdentical(observed.memory()));
		}
	}

	@Test
	void replacementBindingUnsubscribesTheSupersededHandlersAndNotifiesFromTheCurrentHost() {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			var manager = fixture.authority.manager();
			LinkedStorageEndpointData replacement = fixture.createGroup(tagged(new FluidStack(Fluids.WATER, 1000)));
			TankBlockEntity tank = boundTank(BlockPos.ZERO, fixture.endpoint);
			tank.restoreStack(lockedLinkedStack(replacement));
			clearInvocations(level);

			manager.resolveContents(fixture.endpoint.groupId()).orElseThrow().onHandlersInvalidated();
			verify(level, never()).sendBlockUpdated(any(), any(), any(), anyInt());
			manager.resolveContents(replacement.groupId()).orElseThrow().onHandlersInvalidated();

			verify(level).sendBlockUpdated(eq(BlockPos.ZERO), any(), any(), anyInt());
		}
	}

	@Test
	void attachedLoadRestoresSavedLockAndNewLinkedFluid() {
		FluidStack water = tagged(new FluidStack(Fluids.WATER, 1000));
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			LinkedStorageEndpointData replacement = fixture.createGroup(water);
			TankBlockEntity restored = boundTank(BlockPos.ZERO, fixture.endpoint);

			restored.load(savedLock(replacement, true));

			assertEquals(replacement, restored.getLinkedStorageEndpointData());
			assertTrue(restored.isLocked());
			assertSharedFluid(restored.getStorageWrapper(), water, water);
		}
	}

	@Test
	void onLoadSeedsFromTheFluidCurrentlyAtTheLinkedHost() {
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		FluidStack exact = tagged(water);
		try (TankAuthority fixture = new TankAuthority(water)) {
			var manager = fixture.authority.manager();
			LinkedStorageEndpointData secondary = manager.createSecondaryEndpoint(fixture.endpoint).orElseThrow();
			TankBlockEntity restored = new TankBlockEntity(BlockPos.ZERO, ModBlocks.IRON_TANK.get().defaultBlockState());
			restored.load(savedLock(secondary, false));
			restored.setLevel(level);
			fixture.host.getTankFluidHandler().drain(1000, FluidAction.EXECUTE);
			fixture.host.getTankFluidHandler().fill(exact, FluidAction.EXECUTE);
			List<FluidStack> observed = new ArrayList<>();
			manager.subscribeToGroupChanges(secondary.groupId(), () -> observed.add(remembered(fixture.host)));

			restored.onLoad();

			assertEquals(1, observed.size());
			assertTrue(new FluidStack(exact, 1).isFluidStackIdentical(observed.get(0)));
		}
	}

	@Test
	void primaryAttachChangesRetainedUpgradeAccessWithoutPublishingAndUnlockReleasesIt() {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			var manager = fixture.authority.manager();
			TankBlockEntity tank = new TankBlockEntity(BlockPos.ZERO, ModBlocks.IRON_TANK.get().defaultBlockState());
			tank.load(savedLock(fixture.endpoint, true));
			IFluidHandler retained = fixture.host.getFluidHandler().orElseThrow();
			FluidStack offer = tagged(new FluidStack(Fluids.WATER, 1000));
			Runnable observer = mock(Runnable.class);
			manager.subscribeToGroupChanges(fixture.endpoint.groupId(), observer);
			assertTrue(retained.isFluidValid(0, offer));

			tank.setLevel(level);
			assertFalse(retained.isFluidValid(0, offer));
			verifyNoInteractions(observer);
			tank.onLoad();
			tank.toggleLock();

			assertTrue(retained.isFluidValid(0, offer));
		}
	}

	@Test
	void primaryItemCarrierLockChangesRetainedUpgradeAccess() {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			IFluidHandler retained = fixture.host.getFluidHandler().orElseThrow();
			FluidStack offer = tagged(new FluidStack(Fluids.WATER, 1000));
			assertTrue(retained.isFluidValid(0, offer));

			TankItemLinkedStorageEndpointAdapter.synchronizePrimaryCarrier(level, lockedLinkedStack(fixture.endpoint));

			assertFalse(retained.isFluidValid(0, offer));
		}
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void secondaryAutomationOnlyUsesItsOwnLock(boolean primaryLocked) {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			TankBlockEntity primary = boundTank(BlockPos.ZERO, fixture.endpoint);
			LinkedStorageEndpointData endpoint = fixture.authority.manager().createSecondaryEndpoint(fixture.endpoint).orElseThrow();
			TankBlockEntity secondary = boundTank(BlockPos.ZERO.above(), endpoint);
			(primaryLocked ? primary : secondary).toggleLock();
			FluidStack offer = tagged(new FluidStack(Fluids.WATER, 1000));
			IFluidHandler automation = secondary.getExternalFluidHandler(null);
			assertNotNull(automation);

			int accepted = automation.fill(offer, FluidAction.EXECUTE);

			assertEquals(primaryLocked ? 1000 : 0, accepted);
			assertSharedFluid(fixture.host, primaryLocked ? offer : FluidStack.EMPTY, FluidStack.EMPTY);
		}
	}

	@Test
	void unlockingPrimaryClearsSharedMemoryAndPeerDoesNotRelearnThroughLifecycle() {
		FluidStack water = tagged(new FluidStack(Fluids.WATER, 1000));
		try (TankAuthority fixture = new TankAuthority(water)) {
			TankBlockEntity first = boundTank(BlockPos.ZERO, fixture.endpoint);
			LinkedStorageEndpointData secondary = fixture.authority.manager().createSecondaryEndpoint(fixture.endpoint).orElseThrow();
			TankBlockEntity peer = boundTank(BlockPos.ZERO.above(), secondary);
			first.toggleLock();
			peer.toggleLock();
			assertSharedFluid(fixture.host, water, water);

			first.toggleLock();
			assertFalse(first.isLocked());
			assertTrue(peer.isLocked());
			assertSharedFluid(fixture.host, water, FluidStack.EMPTY);
			assertNotNull(peer.getExternalFluidHandler(Direction.NORTH));
			TankBlockEntity.tick(level, peer.getBlockPos(), peer);
			peer.bindLinkedStorage(level, secondary);
			TankBlockEntity restored = new TankBlockEntity(BlockPos.ZERO.above(), peer.getBlockState());
			restored.load(savedLock(secondary, false));
			restored.setLevel(level);
			Runnable observer = mock(Runnable.class);
			fixture.authority.manager().subscribeToGroupChanges(secondary.groupId(), observer);
			restored.onLoad();

			verifyNoInteractions(observer);
			assertTrue(restored.isLocked());
			assertTrue(fixture.host.getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).isInitialized());
			assertSharedFluid(fixture.host, water, FluidStack.EMPTY);
		}
	}

	private static CompoundTag savedLock(LinkedStorageEndpointData endpoint, boolean primary) {
		CompoundTag endpointTag = new CompoundTag();
		endpointTag.putUUID("groupId", endpoint.groupId());
		endpointTag.putUUID("endpointId", endpoint.endpointId());
		endpointTag.putBoolean("primary", primary);
		CompoundTag saved = new CompoundTag();
		saved.put("linkedStorageEndpoint", endpointTag);
		saved.putBoolean("locked", true);
		return saved;
	}

	private static ItemStack lockedLinkedStack(LinkedStorageEndpointData endpoint) {
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		LinkedStorageStackData.setEndpoint(tank, endpoint);
		TankItemContents.setFlag(tank, "locked", true);
		return tank;
	}

	private static LinkedTankState linkedTankState(TankBlockEntity tank) {
		TankStorageWrapper wrapper = tank.getStorageWrapper();
		return new LinkedTankState(tank.getLinkedStorageEndpointData(), wrapper.getLinkedStorageEndpointRole(), tank.isLocked(),
				wrapper.getTankFluidHandler().getFluidInTank(0).copy(), remembered(wrapper));
	}

	private record LinkedTankState(LinkedStorageEndpointData endpoint, Optional<LinkedStorageEndpointRole> role, boolean locked, FluidStack fluid,
			FluidStack memory) {
	}

	private static FluidStack remembered(TankStorageWrapper host) {
		return host.getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).getRemembered();
	}

	@Test
	void installedPumpRejectsAnUnconfiguredPrimaryLock() {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			UpgradeEndpoints endpoints = upgradeEndpoints(fixture, new ItemStack(ModItems.PUMP_UPGRADE.get()));
			FluidStack offer = new FluidStack(Fluids.WATER, 1000);
			FluidTank source = configurePump(fixture, offer);
			endpoints.primary().toggleLock();

			tickUpgrade(endpoints.primary());

			assertTrue(offer.isFluidStackIdentical(source.getFluid()));
			assertSharedFluid(fixture.host, FluidStack.EMPTY, FluidStack.EMPTY);
		}
	}

	@Test
	void installedPumpRejectsAnOfferWithoutTheSecondarysFullTag() {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			UpgradeEndpoints endpoints = upgradeEndpoints(fixture, new ItemStack(ModItems.PUMP_UPGRADE.get()));
			FluidStack offer = new FluidStack(Fluids.WATER, 1000);
			FluidStack exact = tagged(offer);
			FluidTank source = configurePump(fixture, offer);
			rememberAtEndpoint(endpoints.secondary(), exact);

			tickUpgrade(endpoints.primary());

			assertTrue(offer.isFluidStackIdentical(source.getFluid()));
			assertSharedFluid(fixture.host, FluidStack.EMPTY, exact);
		}
	}

	@Test
	void installedPumpTransfersTheExactRememberedFluid() {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			UpgradeEndpoints endpoints = upgradeEndpoints(fixture, new ItemStack(ModItems.PUMP_UPGRADE.get()));
			FluidStack exact = tagged(new FluidStack(Fluids.WATER, 1000));
			FluidTank source = configurePump(fixture, exact);
			rememberAtEndpoint(endpoints.secondary(), exact);

			tickUpgrade(endpoints.primary());

			assertTrue(source.getFluid().isEmpty());
			assertSharedFluid(fixture.host, exact, exact);
		}
	}

	@Test
	void installedPumpIgnoresTheSecondaryLockWithoutLearning() {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY)) {
			UpgradeEndpoints endpoints = upgradeEndpoints(fixture, new ItemStack(ModItems.PUMP_UPGRADE.get()));
			FluidStack offer = new FluidStack(Fluids.WATER, 1000);
			FluidTank source = configurePump(fixture, offer);

			tickUpgrade(endpoints.primary());

			assertTrue(source.getFluid().isEmpty());
			assertSharedFluid(fixture.host, offer, FluidStack.EMPTY);
		}
	}

	private FluidTank configurePump(TankAuthority fixture, FluidStack offer) {
		PumpUpgradeWrapper pump = fixture.host.getUpgradeHandler().getTypeWrappers(ModItems.PUMP_UPGRADE.get().getType()).get(0);
		pump.setInteractWithHand(false);
		pump.setInteractWithWorld(false);
		pump.setInteractWithFluidHandlers(true);
		BlockEntity neighbor = mock(BlockEntity.class);
		when(level.getBlockEntity(BlockPos.ZERO.north())).thenReturn(neighbor);
		FluidTank source = new FluidTank(1000);
		source.setFluid(offer.copy());
		when(neighbor.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.SOUTH)).thenReturn(LazyOptional.of(() -> source));
		return source;
	}

	@Test
	void installedXpPumpLeavesPlayerXpUntouchedAtAnUnconfiguredPrimaryLock() throws Exception {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY); AutoCloseable ignored = bindExperienceTag()) {
			UpgradeEndpoints endpoints = upgradeEndpoints(fixture, new ItemStack(ModItems.XP_PUMP_UPGRADE.get()));
			ServerPlayer player = configureXpPump(fixture);
			endpoints.primary().toggleLock();

			tickUpgrade(endpoints.primary());

			verify(player, never()).giveExperiencePoints(anyInt());
			assertSharedFluid(fixture.host, FluidStack.EMPTY, FluidStack.EMPTY);
		}
	}

	@Test
	void installedXpPumpLeavesPlayerXpUntouchedWhenSecondaryRemembersWater() throws Exception {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY); AutoCloseable ignored = bindExperienceTag()) {
			UpgradeEndpoints endpoints = upgradeEndpoints(fixture, new ItemStack(ModItems.XP_PUMP_UPGRADE.get()));
			ServerPlayer player = configureXpPump(fixture);
			FluidStack water = tagged(new FluidStack(Fluids.WATER, 1000));
			rememberAtEndpoint(endpoints.secondary(), water);

			tickUpgrade(endpoints.primary());

			verify(player, never()).giveExperiencePoints(anyInt());
			assertSharedFluid(fixture.host, FluidStack.EMPTY, water);
		}
	}

	@Test
	void installedXpPumpStoresXpWithItsRememberedTag() throws Exception {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY); AutoCloseable ignored = bindExperienceTag()) {
			UpgradeEndpoints endpoints = upgradeEndpoints(fixture, new ItemStack(ModItems.XP_PUMP_UPGRADE.get()));
			ServerPlayer player = configureXpPump(fixture);
			int xp = XpHelper.getExperienceForLevel(player.experienceLevel);
			FluidStack exact = tagged(experienceFluid(xp));
			rememberAtEndpoint(endpoints.secondary(), exact);

			tickUpgrade(endpoints.primary());

			verify(player).giveExperiencePoints(-xp);
			assertSharedFluid(fixture.host, exact, exact);
		}
	}

	@Test
	void installedXpPumpIgnoresTheSecondaryLockWithoutLearning() throws Exception {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY); AutoCloseable ignored = bindExperienceTag()) {
			UpgradeEndpoints endpoints = upgradeEndpoints(fixture, new ItemStack(ModItems.XP_PUMP_UPGRADE.get()));
			ServerPlayer player = configureXpPump(fixture);
			int xp = XpHelper.getExperienceForLevel(player.experienceLevel);

			tickUpgrade(endpoints.primary());

			verify(player).giveExperiencePoints(-xp);
			assertSharedFluid(fixture.host, experienceFluid(xp), FluidStack.EMPTY);
		}
	}

	private ServerPlayer configureXpPump(TankAuthority fixture) {
		XpPumpUpgradeWrapper pump = fixture.host.getUpgradeHandler().getTypeWrappers(ModItems.XP_PUMP_UPGRADE.get().getType()).get(0);
		pump.setLevel(0);
		pump.setMendItems(false);
		ServerPlayer player = mock(ServerPlayer.class);
		player.experienceLevel = 1;
		when(level.players()).thenReturn(List.of(player));
		return player;
	}

	@Test
	void installedMagnetLeavesTheOrbUntouchedAtAnUnconfiguredPrimaryLock() throws Exception {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY); AutoCloseable ignored = bindExperienceTag()) {
			UpgradeEndpoints endpoints = upgradeEndpoints(fixture, new ItemStack(ModItems.MAGNET_UPGRADE.get()));
			OrbFixture orb = xpOrb();
			endpoints.primary().toggleLock();

			tickUpgrade(endpoints.primary());

			verifyOrbUntouched(orb);
			assertSharedFluid(fixture.host, FluidStack.EMPTY, FluidStack.EMPTY);
		}
	}

	@Test
	void installedMagnetLeavesTheOrbUntouchedWhenSecondaryRemembersWater() throws Exception {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY); AutoCloseable ignored = bindExperienceTag()) {
			UpgradeEndpoints endpoints = upgradeEndpoints(fixture, new ItemStack(ModItems.MAGNET_UPGRADE.get()));
			OrbFixture orb = xpOrb();
			FluidStack water = tagged(new FluidStack(Fluids.WATER, 1000));
			rememberAtEndpoint(endpoints.secondary(), water);

			tickUpgrade(endpoints.primary());

			verifyOrbUntouched(orb);
			assertSharedFluid(fixture.host, FluidStack.EMPTY, water);
		}
	}

	@Test
	@EnabledIfSystemProperty(named = "sophisticatedstorage.test.localCoreAccessTransformer", matches = "true")
	void installedMagnetConsumesTheOrbAndStoresExactlyTheRememberedXp() throws Exception {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY); AutoCloseable ignored = bindExperienceTag()) {
			UpgradeEndpoints endpoints = upgradeEndpoints(fixture, new ItemStack(ModItems.MAGNET_UPGRADE.get()));
			FluidStack exact = tagged(experienceFluid(7));
			rememberAtEndpoint(endpoints.secondary(), exact);
			OrbFixture orb = xpOrb();

			tickUpgrade(endpoints.primary());

			verify(orb.entity()).discard();
			assertSharedFluid(fixture.host, exact, exact);
		}
	}

	@Test
	@EnabledIfSystemProperty(named = "sophisticatedstorage.test.localCoreAccessTransformer", matches = "true")
	void installedMagnetIgnoresTheSecondaryLockWithoutLearning() throws Exception {
		try (TankAuthority fixture = new TankAuthority(FluidStack.EMPTY); AutoCloseable ignored = bindExperienceTag()) {
			UpgradeEndpoints endpoints = upgradeEndpoints(fixture, new ItemStack(ModItems.MAGNET_UPGRADE.get()));
			FluidStack expected = experienceFluid(7);
			OrbFixture orb = xpOrb();

			tickUpgrade(endpoints.primary());

			verify(orb.entity()).discard();
			assertSharedFluid(fixture.host, expected, FluidStack.EMPTY);
			assertTrue(endpoints.secondary().isLocked());
		}
	}

	private OrbFixture xpOrb() throws ReflectiveOperationException {
		ExperienceOrb orb = mock(ExperienceOrb.class);
		Field count = ExperienceOrb.class.getDeclaredField("count");
		count.setAccessible(true);
		count.setInt(orb, 1);
		when(orb.getValue()).thenReturn(7);
		when(orb.isAlive()).thenReturn(true);
		when(orb.getPersistentData()).thenReturn(new CompoundTag());
		when(level.getEntitiesOfClass(eq(ExperienceOrb.class), any(), any())).thenReturn(List.of(orb));
		return new OrbFixture(orb, count);
	}

	private void verifyOrbUntouched(OrbFixture orb) throws IllegalAccessException {
		verify(level, never()).getEntitiesOfClass(eq(ExperienceOrb.class), any(), any());
		verify(orb.entity(), never()).discard();
		assertEquals(1, orb.count().getInt(orb.entity()));
	}

	private record OrbFixture(ExperienceOrb entity, Field count) {
	}

	private UpgradeEndpoints upgradeEndpoints(TankAuthority fixture, ItemStack upgrade) {
		fixture.host.getUpgradeHandler().setStackInSlot(0, upgrade);
		LinkedStorageEndpointData secondary = fixture.authority.manager().createSecondaryEndpoint(fixture.endpoint).orElseThrow();
		TankBlockEntity first = boundTank(BlockPos.ZERO, fixture.endpoint);
		TankBlockEntity peer = boundTank(BlockPos.ZERO.above(), secondary);
		peer.toggleLock();
		return new UpgradeEndpoints(first, peer);
	}

	private TankBlockEntity boundTank(BlockPos pos, LinkedStorageEndpointData data) {
		TankBlockEntity endpoint = new TankBlockEntity(pos, ModBlocks.IRON_TANK.get().defaultBlockState());
		endpoint.setLevel(level);
		when(level.getBlockEntity(pos)).thenReturn(endpoint);
		when(level.getBlockState(pos)).thenReturn(endpoint.getBlockState());
		endpoint.onLoad();
		endpoint.bindLinkedStorage(level, data);
		return endpoint;
	}

	private record UpgradeEndpoints(TankBlockEntity primary, TankBlockEntity secondary) {
	}

	private void tickUpgrade(TankBlockEntity endpoint) {
		when(level.getGameTime()).thenReturn(100L);
		TankBlockEntity.tick(level, BlockPos.ZERO, endpoint);
	}

	private static void rememberAtEndpoint(TankBlockEntity endpoint, FluidStack fluid) {
		rememberThroughPlayerAccess(endpoint.getLiveFluidAccess(true).orElseThrow(), fluid);
	}

	private static void rememberAtEndpoint(TankStorageWrapper host, FluidStack fluid) {
		rememberThroughPlayerAccess(host.getFluidAccess(() -> true, true), fluid);
	}

	private static void rememberThroughPlayerAccess(IFluidHandler player, FluidStack fluid) {
		assertEquals(fluid.getAmount(), player.fill(fluid, FluidAction.EXECUTE));
		assertTrue(fluid.isFluidStackIdentical(player.drain(fluid.getAmount(), FluidAction.EXECUTE)));
	}

	private static void assertSharedFluid(TankStorageWrapper host, FluidStack stored, FluidStack memory) {
		FluidStack actual = host.getTankFluidHandler().getFluidInTank(0);
		assertEquals(stored.getAmount(), actual.getAmount());
		assertTrue(actual.isEmpty() || stored.isFluidEqual(actual));
		assertTrue((memory.isEmpty() ? FluidStack.EMPTY : new FluidStack(memory, 1)).isFluidStackIdentical(remembered(host)));
	}

	private static FluidStack tagged(FluidStack offered) {
		FluidStack stack = offered.copy();
		stack.getOrCreateTag().putString("name", "Remembered fluid");
		return stack;
	}

	private static FluidStack experienceFluid(int points) {
		return new FluidStack(ModFluids.XP_STILL.get(), XpHelper.wholeExperienceToLiquid(points));
	}

	private static AutoCloseable bindExperienceTag() {
		Holder.Reference<Fluid> holder = ModFluids.XP_STILL.get().builtInRegistryHolder();
		List<TagKey<Fluid>> original = holder.tags().toList();
		List<TagKey<Fluid>> tags = new ArrayList<>(original);
		tags.add(ModFluids.EXPERIENCE_TAG);
		holder.bindTags(tags);
		return () -> holder.bindTags(original);
	}

	private final class TankAuthority implements AutoCloseable {
		private final DimensionDataStorage disk;
		private final MockedStatic<LinkedStorageHostFactories> factories;
		private final LinkedStorageGroupsSavedData authority;
		private final LinkedStorageEndpointData endpoint;
		private final TankLinkedStorageHostWrapper host;

		private TankAuthority(FluidStack fluid) {
			disk = openDisk();
			MinecraftServer server = mock(MinecraftServer.class);
			when(level.getServer()).thenReturn(server);
			when(server.getLevel(Level.OVERWORLD)).thenReturn(level);
			when(level.getDataStorage()).thenReturn(disk);
			when(level.getLightEngine()).thenReturn(mock(LevelLightEngine.class));
			factories = mockStatic(LinkedStorageHostFactories.class);
			ILinkedStorageHostFactory tankFactory = TankLinkedStorageHostWrapper::create;
			factories.when(() -> LinkedStorageHostFactories.get(TankLinkedStorageHostWrapper.FACTORY_ID)).thenReturn(Optional.of(tankFactory));
			authority = LinkedStorageGroupsSavedData.get(level);
			endpoint = createGroup(fluid);
			host = (TankLinkedStorageHostWrapper) authority.manager().resolveVirtualHost(endpoint.groupId()).orElseThrow();
			host.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.PUMP_UPGRADE.get()));
		}

		private LinkedStorageEndpointData createGroup(FluidStack fluid) {
			UUID primary = UUID.randomUUID();
			ItemStack legacy = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
			if (!fluid.isEmpty()) {
				legacy.getOrCreateTag().put("fluidContents", fluid.writeToNBT(new CompoundTag()));
			}
			UUID id = authority.manager().createGroup(UUID.randomUUID(), primary, new LinkedStorageHostDescriptor(TankLinkedStorageHostWrapper.FACTORY_ID,
					TankLinkedStorageHostWrapper.carrier(TankTier.IRON, 1, Component.literal("Shared"), false)), TankItemContents.read(legacy));
			return new LinkedStorageEndpointData(id, primary);
		}

		private void partitionIfRequested(boolean partition) {
			if (partition) {
				host.applyPartition(host.saveCanonicalData(new CompoundTag()));
			}
		}

		private DimensionDataStorage openDisk() {
			return new DimensionDataStorage(authorityDirectory.toFile(), DataFixers.getDataFixer());
		}

		private TankLinkedStorageHostWrapper reload() {
			disk.save();
			when(level.getDataStorage()).thenReturn(openDisk());
			LinkedStorageGroupsSavedData reloaded = LinkedStorageGroupsSavedData.get(level);
			assertNotSame(authority, reloaded);
			return (TankLinkedStorageHostWrapper) reloaded.manager().resolveVirtualHost(endpoint.groupId()).orElseThrow();
		}

		@Override
		public void close() {
			factories.close();
		}
	}

	@Test
	void onVirtualCarrierChangedUpdatesCapacityWithoutLosingCanonicalFluid() {
		HostFixture fixture = sharedHost();
		CompoundTag carrier = TankLinkedStorageHostWrapper.carrier(TankTier.GOLD, 2, Component.literal("Resized"), true);

		fixture.host.onVirtualCarrierChanged(carrier);

		assertEquals(128000, fixture.host.getCapacity());
		assertEquals(50000, fixture.host.getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(Optional.of(fixture.id), fixture.host.getContentsUuid());
	}

	@Test
	void fillThroughALockedEndpointPersistsMatchingFluid() {
		HostFixture fixture = sharedHost();
		fixture.host.onVirtualCarrierChanged(TankLinkedStorageHostWrapper.carrier(TankTier.GOLD, 2, Component.literal("Resized"), true));
		IFluidHandler endpoint = fixture.host.getFluidAccess(() -> true, false);
		clearInvocations(fixture.contents);

		int filled = endpoint.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(1000, filled);
		assertEquals(51000, fixture.host.getTankFluidHandler().getFluidInTank(0).getAmount());
		verify(fixture.contents, atLeastOnce()).markChanged();
	}

	@Test
	void ordinaryItemCapabilityIgnoresTheLegacyLockFlag() {
		ItemStack ordinary = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		TankItemContents.setFlag(ordinary, "locked", true);
		IFluidHandlerItem capability = Objects.requireNonNull(TankItemStorageWrapper.getCapability(ordinary));

		int accepted = capability.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.SIMULATE);

		assertEquals(1000, accepted);
	}

	@Test
	void fillThroughALockedEndpointRejectsDifferentFluid() {
		HostFixture fixture = sharedHost();
		fixture.host.onVirtualCarrierChanged(TankLinkedStorageHostWrapper.carrier(TankTier.GOLD, 2, Component.literal("Resized"), true));
		IFluidHandler endpoint = fixture.host.getFluidAccess(() -> true, false);

		int filled = endpoint.fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertEquals(50000, fixture.host.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void drainThroughALockedEndpointRemovesAllMatchingFluid() {
		HostFixture fixture = sharedHost();
		fixture.host.onVirtualCarrierChanged(TankLinkedStorageHostWrapper.carrier(TankTier.GOLD, 2, Component.literal("Resized"), true));
		IFluidHandler endpoint = fixture.host.getFluidAccess(() -> true, false);
		endpoint.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		FluidStack drained = endpoint.drain(51000, FluidAction.EXECUTE);

		assertEquals(51000, drained.getAmount());
		assertTrue(fixture.host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void fillRejectsAnEmptyLockedEndpointAfterDraining() {
		HostFixture fixture = sharedHost();
		fixture.host.onVirtualCarrierChanged(TankLinkedStorageHostWrapper.carrier(TankTier.GOLD, 2, Component.literal("Resized"), true));
		ContentsFilteredFluidHandler endpoint = new ContentsFilteredFluidHandler(fixture.host.getTankFluidHandler(), () -> true);
		endpoint.drain(50000, FluidAction.EXECUTE);

		int filled = endpoint.fill(new FluidStack(Fluids.WATER, 1), FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertTrue(fixture.host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	private static void populate(TankItemStorageWrapper wrapper, ContentsKind kind) {
		switch (kind) {
			case FLUID -> wrapper.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1234), FluidAction.EXECUTE);
			case UPGRADE -> wrapper.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.PUMP_UPGRADE.get()));
			case CONTAINER -> wrapper.getContainerInventory().setStackInSlot(0, new ItemStack(Items.BUCKET));
		}
	}

	private static HostFixture sharedHost() {
		ILinkedStorageContents contents = mock(ILinkedStorageContents.class);
		UUID id = UUID.randomUUID();
		when(contents.getContents()).thenReturn(new CompoundTag());
		when(contents.groupId()).thenReturn(id);
		TankLinkedStorageHostWrapper host = TankLinkedStorageHostWrapper.create(contents,
				TankLinkedStorageHostWrapper.carrier(TankTier.IRON, 3, Component.literal("Shared"), false));
		host.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
		host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 50000), FluidAction.EXECUTE);
		return new HostFixture(contents, id, host);
	}

	private enum ContentsKind {
		FLUID, UPGRADE, CONTAINER
	}

	private record HostFixture(ILinkedStorageContents contents, UUID id, TankLinkedStorageHostWrapper host) {
	}
}
