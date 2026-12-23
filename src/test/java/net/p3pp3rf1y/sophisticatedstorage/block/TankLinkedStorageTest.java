package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.init.ModFluids;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ClientLinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageEndpointAdapter.Compatibility;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageHostFactory;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointRole;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupManager;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupsSavedData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageHostDescriptor;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageHostFactories;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.pump.PumpUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedcore.upgrades.xppump.XpPumpUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedcore.util.XpHelper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import net.p3pp3rf1y.sophisticatedstorage.settings.FluidMemorySettingsCategory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import javax.annotation.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static java.util.Objects.requireNonNull;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TankLinkedStorageTest {
	private MockedStatic<RegistryHelper> registry;
	private ServerLevel level;
	@Nullable
	private TankAuthority upgradeAuthority;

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
		RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
		registry = mockStatic(RegistryHelper.class, CALLS_REAL_METHODS);
		registry.when(RegistryHelper::getRegistryAccess).thenReturn(Optional.of(registries));
		level = mock(ServerLevel.class);
		when(level.registryAccess()).thenReturn(registries);
	}

	@AfterEach
	void closeRegistryMock() {
		if (upgradeAuthority != null) {
			upgradeAuthority.close();
		}
		ClientLinkedStorageContents.clear();
		registry.close();
	}

	@Test
	void fillRejectsDifferentComponentsOnALockedLinkedItem() {
		ItemStack linked = lockedLinkedItemRemembering(rememberedWater());
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(linked);

		int accepted = capability.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.SIMULATE);

		assertEquals(0, accepted);
	}

	@Test
	void fillAcceptsExactRememberedComponentsOnALockedLinkedItem() {
		FluidStack remembered = rememberedWater();
		ItemStack linked = lockedLinkedItemRemembering(remembered);
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(linked);

		int accepted = capability.fill(remembered, FluidAction.SIMULATE);

		assertEquals(1000, accepted);
	}

	@Test
	void fillThroughARetainedCapabilityStillRespectsSharedMemoryAfterLocalUnlock() {
		ItemStack linked = lockedLinkedItemRemembering(rememberedWater());
		IFluidHandlerItem retained = TankItemStorageWrapper.getCapability(linked);
		linked.remove(ModDataComponents.LOCKED);

		int accepted = retained.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.SIMULATE);

		assertEquals(0, accepted);
	}

	private static FluidStack rememberedWater() {
		return namedFluid(new FluidStack(Fluids.WATER, 1000));
	}

	private static ItemStack lockedLinkedItemRemembering(FluidStack remembered) {
		HostFixture fixture = sharedHost();
		fixture.host.getTankFluidHandler().drain(50000, FluidAction.EXECUTE);
		fixture.host.getFluidAccess(() -> true, true).fill(remembered, FluidAction.EXECUTE);
		fixture.host.getTankFluidHandler().drain(1000, FluidAction.EXECUTE);
		CompoundTag descriptor = new CompoundTag();
		descriptor.putString(LinkedStorageHostDescriptor.FACTORY_ID_TAG, TankLinkedStorageHostWrapper.FACTORY_ID.toString());
		descriptor.put(LinkedStorageHostDescriptor.VIRTUAL_CARRIER_TAG, fixture.host.getVirtualCarrierSnapshot().orElseThrow());
		ClientLinkedStorageContents.updateHostDescriptor(fixture.id, descriptor);
		ClientLinkedStorageContents.updateContents(fixture.id, 1, fixture.contents.contents(), Component.literal("Shared"), 0, 2, 0);
		ItemStack linked = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		linked.set(ModDataComponents.LOCKED, true);
		linked.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(fixture.id, UUID.randomUUID()));
		linked.set(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT, true);
		return linked;
	}

	@Test
	void getCapabilityIgnoresLegacyLockOnAnOrdinaryTankItem() {
		ItemStack ordinary = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		ordinary.set(ModDataComponents.LOCKED, true);
		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(ordinary);

		int accepted = capability.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.SIMULATE);

		assertEquals(1000, accepted);
	}

	@Test
	void saveKeepsCachedUpgradeExtractionAfterAFluidSave() {
		try (TankAuthority storage = new TankAuthority()) {
			UpgradeHandler cached = storage.host.getUpgradeHandler();
			fillAuthoritativeTank(storage.host);

			ItemStack extracted = cached.extractItem(0, 1, false);
			TankLinkedStorageHostWrapper restored = storage.reload();

			assertTrue(extracted.is(ModItems.PUMP_UPGRADE));
			assertTrue(restored.getUpgradeHandler().getStackInSlot(0).isEmpty());
			assertStoredFluid(restored, new FluidStack(Fluids.WATER, 1000));
		}
	}

	@Test
	void saveKeepsCachedUpgradeInsertionAfterAFluidSave() {
		try (TankAuthority storage = new TankAuthority()) {
			UpgradeHandler cached = storage.host.getUpgradeHandler();
			fillAuthoritativeTank(storage.host);
			cached.extractItem(0, 1, false);

			ItemStack remainder = cached.insertItem(1, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()), false);
			TankLinkedStorageHostWrapper restored = storage.reload();

			assertTrue(remainder.isEmpty());
			assertTrue(restored.getUpgradeHandler().getStackInSlot(0).isEmpty());
			assertTrue(restored.getUpgradeHandler().getStackInSlot(1).is(ModItems.STACK_UPGRADE_TIER_1));
			assertStoredFluid(restored, new FluidStack(Fluids.WATER, 1000));
		}
	}

	@Test
	void saveKeepsCachedUpgradeExtractionAfterPartitionAndAFluidSave() {
		try (TankAuthority storage = new TankAuthority()) {
			storage.host.applyPartition(storage.host.saveCanonicalData(new CompoundTag()));
			UpgradeHandler cached = storage.host.getUpgradeHandler();
			fillAuthoritativeTank(storage.host);

			ItemStack extracted = cached.extractItem(0, 1, false);
			TankLinkedStorageHostWrapper restored = storage.reload();

			assertTrue(extracted.is(ModItems.PUMP_UPGRADE));
			assertTrue(restored.getUpgradeHandler().getStackInSlot(0).isEmpty());
			assertStoredFluid(restored, new FluidStack(Fluids.WATER, 1000));
		}
	}

	@Test
	void saveKeepsCachedUpgradeInsertionAfterPartitionAndAFluidSave() {
		try (TankAuthority storage = new TankAuthority()) {
			storage.host.applyPartition(storage.host.saveCanonicalData(new CompoundTag()));
			UpgradeHandler cached = storage.host.getUpgradeHandler();
			fillAuthoritativeTank(storage.host);
			cached.extractItem(0, 1, false);

			ItemStack remainder = cached.insertItem(1, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()), false);
			TankLinkedStorageHostWrapper restored = storage.reload();

			assertTrue(remainder.isEmpty());
			assertTrue(restored.getUpgradeHandler().getStackInSlot(0).isEmpty());
			assertTrue(restored.getUpgradeHandler().getStackInSlot(1).is(ModItems.STACK_UPGRADE_TIER_1));
			assertStoredFluid(restored, new FluidStack(Fluids.WATER, 1000));
		}
	}

	private static void fillAuthoritativeTank(TankLinkedStorageHostWrapper host) {
		assertEquals(1000, host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE));
	}

	@Test
	void restoreStackPublishesTheSecondaryLockAndSeededColdHost() {
		try (TankAuthority storage = new TankAuthority()) {
			FluidStack water = rememberedWater();
			LinkedStorageGroupManager manager = storage.authority.manager();
			LinkedStorageEndpointData primary = createColdFilledGroup(manager, water);
			LinkedStorageEndpointData secondary = manager.createSecondaryEndpoint(primary).orElseThrow();
			ItemStack incoming = lockedLinkedStack(secondary);
			incoming.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(water));
			TankBlockEntity tank = attachedTank();
			List<LinkedTankState> notifications = new ArrayList<>();
			manager.subscribeToGroupChanges(secondary.groupId(), () -> notifications.add(LinkedTankState.capture(tank)));

			tank.restoreStack(incoming);

			assertEquals(1, notifications.size());
			LinkedTankState observed = notifications.getFirst();
			assertEquals(secondary, observed.endpoint());
			assertEquals(Optional.of(LinkedStorageEndpointRole.SECONDARY), observed.role());
			assertTrue(observed.locked());
			assertTrue(FluidStack.matches(water, observed.fluid()));
			assertTrue(FluidStack.matches(water.copyWithAmount(1), observed.remembered()));
		}
	}

	private record LinkedTankState(@Nullable LinkedStorageEndpointData endpoint, Optional<LinkedStorageEndpointRole> role, boolean locked, FluidStack fluid,
			FluidStack remembered) {
		private static LinkedTankState capture(TankBlockEntity tank) {
			TankStorageWrapper wrapper = tank.getStorageWrapper();
			return new LinkedTankState(tank.getLinkedStorageEndpointData(), wrapper.getLinkedStorageEndpointRole(), tank.isLocked(),
					wrapper.getTankFluidHandler().getFluidInTank(0).copy(), rememberedFluid(wrapper));
		}
	}

	@Test
	void onHandlersInvalidatedIgnoresTheSupersededBinding() {
		try (TankAuthority storage = new TankAuthority()) {
			ReplacedBinding binding = bindWithReplacement(storage);

			binding.superseded().onHandlersInvalidated();

			verify(level, never()).sendBlockUpdated(any(), any(), any(), anyInt());
		}
	}

	@Test
	void onHandlersInvalidatedNotifiesTheReplacementBinding() {
		try (TankAuthority storage = new TankAuthority()) {
			ReplacedBinding binding = bindWithReplacement(storage);

			binding.replacement().onHandlersInvalidated();

			verify(level).sendBlockUpdated(eq(BlockPos.ZERO), any(), any(), anyInt());
		}
	}

	private ReplacedBinding bindWithReplacement(TankAuthority storage) {
		LinkedStorageGroupManager manager = storage.authority.manager();
		LinkedStorageEndpointData first = new LinkedStorageEndpointData(storage.id, storage.primary);
		LinkedStorageEndpointData replacement = createColdFilledGroup(manager, rememberedWater());
		TankBlockEntity tank = attachedTank();
		tank.bindLinkedStorage(level, first);
		tank.restoreStack(lockedLinkedStack(replacement));
		clearInvocations(level);
		return new ReplacedBinding(manager.resolveContents(first.groupId()).orElseThrow(), manager.resolveContents(replacement.groupId()).orElseThrow());
	}

	private record ReplacedBinding(ILinkedStorageContents superseded, ILinkedStorageContents replacement) {
	}

	@Test
	void loadAdditionalRestoresTheSavedLockAndLinkedFluidOnAnAttachedTank() {
		try (TankAuthority storage = new TankAuthority()) {
			FluidStack water = rememberedWater();
			LinkedStorageEndpointData replacement = createColdFilledGroup(storage.authority.manager(), water);
			TankBlockEntity tank = attachedTank();
			tank.loadAdditional(savedLockedTankTag(replacement), level.registryAccess());

			assertEquals(replacement, tank.getLinkedStorageEndpointData());
			assertTrue(tank.isLocked());
			assertStoredFluid(tank.getStorageWrapper(), water);
			assertTrue(FluidStack.matches(water.copyWithAmount(1), rememberedFluid(tank.getStorageWrapper())));
		}
	}

	private TankBlockEntity attachedTank() {
		TankBlockEntity tank = new TankBlockEntity(BlockPos.ZERO, ModBlocks.IRON_TANK.get().defaultBlockState());
		tank.setLevel(level);
		return tank;
	}

	private static ItemStack lockedLinkedStack(LinkedStorageEndpointData endpoint) {
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK.get());
		tank.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, endpoint);
		tank.set(ModDataComponents.LOCKED, true);
		return tank;
	}

	private LinkedStorageEndpointData createColdFilledGroup(LinkedStorageGroupManager manager, FluidStack fluid) {
		ItemStack legacy = new ItemStack(ModBlocks.IRON_TANK.get());
		legacy.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(fluid));
		UUID primary = UUID.randomUUID();
		UUID group = manager.createGroup(UUID.randomUUID(), primary,
				new LinkedStorageHostDescriptor(TankLinkedStorageHostWrapper.FACTORY_ID,
						TankLinkedStorageHostWrapper.carrier(TankTier.IRON, 1, Component.literal("Unlocked primary"), false)),
				TankItemContents.read(legacy, level.registryAccess()));
		return new LinkedStorageEndpointData(group, primary);
	}

	@Test
	void setLevelBindsTheLinkedHostWithoutSeedingOrPublishingMemory() {
		try (TankAuthority storage = new TankAuthority()) {
			FluidStack water = rememberedWater();
			TankBlockEntity restored = savedLockedSecondary(storage, water);
			Runnable observer = mock(Runnable.class);
			storage.authority.manager().subscribeToGroupChanges(storage.id, observer);

			restored.setLevel(level);

			verifyNoInteractions(observer);
			verify(level, never()).sendBlockUpdated(any(), any(), any(), anyInt());
			assertFalse(storage.host.getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).isInitialized());
			assertNull(restored.getExternalFluidHandler(null));
			assertStoredFluid(restored.getStorageWrapper(), water);
		}
	}

	@Test
	void setLevelDoesNotPublishAfterAttachingToTheSameLevelAgain() {
		try (TankAuthority storage = new TankAuthority()) {
			FluidStack water = rememberedWater();
			TankBlockEntity restored = savedLockedSecondary(storage, water);
			restored.setLevel(level);
			Runnable observer = mock(Runnable.class);
			storage.authority.manager().subscribeToGroupChanges(storage.id, observer);

			restored.setLevel(level);

			verifyNoInteractions(observer);
			verify(level, never()).sendBlockUpdated(any(), any(), any(), anyInt());
			assertStoredFluid(restored.getStorageWrapper(), water);
		}
	}

	@Test
	void onLoadSeedsAndPublishesMemoryFromTheCurrentLinkedFluid() {
		try (TankAuthority storage = new TankAuthority()) {
			FluidStack water = rememberedWater();
			TankBlockEntity restored = savedLockedSecondary(storage, water);
			restored.setLevel(level);
			restored.setLevel(level);
			FluidStack replacement = water.copy();
			replacement.set(DataComponents.CUSTOM_NAME, Component.literal("Current host fluid"));
			storage.host.getTankFluidHandler().drain(water.getAmount(), FluidAction.EXECUTE);
			storage.host.getTankFluidHandler().fill(replacement, FluidAction.EXECUTE);
			storage.authority.setDirty(false);
			List<FluidStack> notifications = new ArrayList<>();
			List<IFluidHandler> capabilities = new ArrayList<>();
			storage.authority.manager().subscribeToGroupChanges(storage.id, () -> {
				notifications.add(rememberedFluid(storage.host));
				capabilities.add(restored.getExternalFluidHandler(null));
			});

			restored.onLoad();

			assertEquals(1, notifications.size());
			assertTrue(FluidStack.matches(replacement.copyWithAmount(1), notifications.getFirst()));
			assertNull(capabilities.getFirst());
			assertTrue(FluidStack.matches(replacement, requireNonNull(restored.getExternalFluidHandler(null)).getFluidInTank(0)));
			assertTrue(storage.authority.isDirty());
		}
	}

	@Test
	void onLoadKeepsThePrimaryCapabilityClosedThroughDescriptorAndMemoryPublication() {
		try (TankAuthority storage = new TankAuthority()) {
			FluidStack water = rememberedWater();
			LinkedStorageGroupManager manager = storage.authority.manager();
			LinkedStorageEndpointData primary = createColdFilledGroup(manager, water);
			TankBlockEntity restored = savedLockedTank(primary);
			restored.setLevel(level);
			TankLinkedStorageHostWrapper host = (TankLinkedStorageHostWrapper) manager.resolveVirtualHost(primary, false).orElseThrow();
			List<IFluidHandler> capabilities = new ArrayList<>();
			List<FluidStack> notifications = new ArrayList<>();
			List<Boolean> descriptorLocks = new ArrayList<>();
			manager.subscribeToGroupChanges(primary.groupId(), () -> {
				capabilities.add(restored.getExternalFluidHandler(null));
				notifications.add(rememberedFluid(host));
				descriptorLocks.add(manager.getHostDescriptor(primary.groupId()).orElseThrow().virtualCarrier().getBoolean("locked"));
			});
			storage.authority.setDirty(false);

			restored.onLoad();

			assertEquals(List.of(true, true), descriptorLocks);
			assertNull(capabilities.get(0));
			assertNull(capabilities.get(1));
			assertTrue(FluidStack.matches(water.copyWithAmount(1), notifications.get(0)));
			assertTrue(FluidStack.matches(water.copyWithAmount(1), notifications.get(1)));
			assertTrue(storage.authority.isDirty());
			assertTrue(FluidStack.matches(water, requireNonNull(restored.getExternalFluidHandler(null)).getFluidInTank(0)));
		}
	}

	@Test
	void onLoadPersistsLegacyMemoryForAColdLinkedGroup() {
		try (TankAuthority storage = new TankAuthority()) {
			FluidStack water = rememberedWater();
			LinkedStorageGroupManager manager = storage.authority.manager();
			LinkedStorageEndpointData primary = createColdFilledGroup(manager, water);
			LinkedStorageEndpointData secondary = manager.createSecondaryEndpoint(primary).orElseThrow();
			TankBlockEntity restored = savedLockedTank(secondary);
			Runnable observer = mock(Runnable.class);
			manager.subscribeToGroupChanges(primary.groupId(), observer);
			restored.setLevel(level);
			storage.authority.setDirty(false);

			restored.onLoad();

			verify(observer).run();
			assertTrue(storage.authority.isDirty());
			TankLinkedStorageHostWrapper host = (TankLinkedStorageHostWrapper) manager.resolveVirtualHost(primary, false).orElseThrow();
			assertSame(host, restored.getStorageWrapper().getLinkedStorage().orElseThrow());
			assertStoredFluid(host, water);
			assertTrue(FluidStack.matches(water.copyWithAmount(1), rememberedFluid(host)));
		}
	}

	@Test
	void onLoadLeavesExplicitlyEmptyLinkedMemoryUntouched() {
		try (TankAuthority storage = new TankAuthority()) {
			FilledLinkedPair pair = filledLockedPair(storage);
			pair.primary().toggleLock();
			TankBlockEntity restored = savedLockedTank(requireNonNull(pair.peer().getLinkedStorageEndpointData()));
			restored.setLevel(level);
			Runnable observer = mock(Runnable.class);
			storage.authority.manager().subscribeToGroupChanges(storage.id, observer);

			restored.onLoad();

			verifyNoInteractions(observer);
			assertStoredFluid(storage.host, pair.water());
			assertExplicitEmptyMemory(storage.host);
		}
	}

	private TankBlockEntity savedLockedSecondary(TankAuthority storage, FluidStack water) {
		storage.host.getTankFluidHandler().fill(water, FluidAction.EXECUTE);
		LinkedStorageEndpointData primary = new LinkedStorageEndpointData(storage.id, storage.primary);
		LinkedStorageEndpointData secondary = storage.authority.manager().createSecondaryEndpoint(primary).orElseThrow();
		return savedLockedTank(secondary);
	}

	private TankBlockEntity savedLockedTank(LinkedStorageEndpointData endpoint) {
		TankBlockEntity tank = new TankBlockEntity(BlockPos.ZERO, ModBlocks.IRON_TANK.get().defaultBlockState());
		tank.loadAdditional(savedLockedTankTag(endpoint), level.registryAccess());
		return tank;
	}

	private static CompoundTag savedLockedTankTag(LinkedStorageEndpointData endpoint) {
		CompoundTag endpointTag = new CompoundTag();
		endpointTag.putUUID("groupId", endpoint.groupId());
		endpointTag.putUUID("endpointId", endpoint.endpointId());
		CompoundTag saved = new CompoundTag();
		saved.put("linkedStorageEndpoint", endpointTag);
		saved.putBoolean("locked", true);
		return saved;
	}

	@Test
	void setLevelInstallsTheSavedPrimaryLockInARetainedUpgradeViewWithoutPublishing() {
		try (TankAuthority storage = new TankAuthority()) {
			TankBlockEntity restored = savedLockedTank(new LinkedStorageEndpointData(storage.id, storage.primary));
			IFluidHandler retained = storage.host.getFluidHandler().orElseThrow();
			FluidStack water = rememberedWater();
			assertTrue(retained.isFluidValid(0, water));
			Runnable observer = mock(Runnable.class);
			storage.authority.manager().subscribeToGroupChanges(storage.id, observer);

			restored.setLevel(level);

			assertFalse(retained.isFluidValid(0, water));
			verifyNoInteractions(observer);
		}
	}

	@Test
	void toggleLockUnlocksARetainedUpgradeView() {
		try (TankAuthority storage = new TankAuthority()) {
			TankBlockEntity primary = boundTank(BlockPos.ZERO, new LinkedStorageEndpointData(storage.id, storage.primary));
			primary.toggleLock();
			IFluidHandler retained = storage.host.getFluidHandler().orElseThrow();
			FluidStack water = rememberedWater();
			assertFalse(retained.isFluidValid(0, water));

			primary.toggleLock();

			assertTrue(retained.isFluidValid(0, water));
		}
	}

	@Test
	void synchronizePrimaryCarrierUpdatesARetainedUpgradeViewFromThePrimaryItem() {
		try (TankAuthority storage = new TankAuthority()) {
			ItemStack primary = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
			primary.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(storage.id, storage.primary));
			primary.set(ModDataComponents.LOCKED, true);
			IFluidHandler retained = storage.host.getFluidHandler().orElseThrow();
			FluidStack water = rememberedWater();
			assertTrue(retained.isFluidValid(0, water));

			TankItemLinkedStorageEndpointAdapter.synchronizePrimaryCarrier(level, primary);

			assertFalse(retained.isFluidValid(0, water));
		}
	}

	@Test
	void getExternalFluidHandlerRejectsAnUnconfiguredSecondaryLockWithAnUnlockedPrimary() {
		try (TankAuthority storage = new TankAuthority()) {
			LinkedStorageEndpointData primaryData = new LinkedStorageEndpointData(storage.id, storage.primary);
			TankBlockEntity primary = boundTank(BlockPos.ZERO, primaryData);
			TankBlockEntity secondary = boundTank(BlockPos.ZERO.above(), storage.authority.manager().createSecondaryEndpoint(primaryData).orElseThrow());
			secondary.toggleLock();
			IFluidHandler capability = secondary.getExternalFluidHandler(null);

			int accepted = capability.fill(rememberedWater(), FluidAction.EXECUTE);

			assertEquals(0, accepted);
			assertFalse(primary.isLocked());
			assertStoredFluid(storage.host, FluidStack.EMPTY);
		}
	}

	@Test
	void getExternalFluidHandlerAllowsAnUnlockedSecondaryFillWithALockedPrimary() {
		try (TankAuthority storage = new TankAuthority()) {
			LinkedStorageEndpointData primaryData = new LinkedStorageEndpointData(storage.id, storage.primary);
			TankBlockEntity primary = boundTank(BlockPos.ZERO, primaryData);
			TankBlockEntity secondary = boundTank(BlockPos.ZERO.above(), storage.authority.manager().createSecondaryEndpoint(primaryData).orElseThrow());
			primary.toggleLock();
			IFluidHandler capability = secondary.getExternalFluidHandler(null);
			FluidStack water = rememberedWater();

			int accepted = capability.fill(water, FluidAction.EXECUTE);

			assertEquals(water.getAmount(), accepted);
			assertStoredFluid(storage.host, water);
			assertTrue(rememberedFluid(storage.host).isEmpty());
		}
	}

	@Test
	void bindLinkedStorageDoesNotReseedAFilledHostAfterAnotherEndpointUnlocks() {
		try (TankAuthority storage = new TankAuthority()) {
			LinkedStorageGroupManager manager = storage.authority.manager();
			LinkedStorageEndpointData first = manager.createSecondaryEndpoint(new LinkedStorageEndpointData(storage.id, storage.primary)).orElseThrow();
			LinkedStorageEndpointData second = manager.createSecondaryEndpoint(new LinkedStorageEndpointData(storage.id, storage.primary)).orElseThrow();
			FluidStack water = rememberedWater();
			storage.host.getTankFluidHandler().fill(water, FluidAction.EXECUTE);
			TankBlockEntity unlocked = new TankBlockEntity(BlockPos.ZERO, ModBlocks.IRON_TANK.get().defaultBlockState());
			unlocked.setLevel(level);
			unlocked.installSavedLock(true);
			unlocked.bindLinkedStorage(level, first);
			assertTrue(FluidStack.matches(water.copyWithAmount(1), rememberedFluid(storage.host)));
			unlocked.toggleLock();
			TankBlockEntity stillLocked = new TankBlockEntity(BlockPos.ZERO.above(), ModBlocks.IRON_TANK.get().defaultBlockState());
			stillLocked.setLevel(level);
			stillLocked.installSavedLock(true);

			stillLocked.bindLinkedStorage(level, second);

			assertFalse(unlocked.isLocked());
			assertTrue(stillLocked.isLocked());
			assertStoredFluid(storage.host, water);
			assertTrue(rememberedFluid(storage.host).isEmpty());
		}
	}

	@Test
	void toggleLockClearsSharedMemoryWithoutUnlockingTheAlreadyBoundPeer() {
		try (TankAuthority storage = new TankAuthority()) {
			FilledLinkedPair pair = filledLockedPair(storage);

			pair.primary().toggleLock();

			assertFalse(pair.primary().isLocked());
			assertTrue(pair.peer().isLocked());
			assertStoredFluid(storage.host, pair.water());
			assertExplicitEmptyMemory(storage.host);
		}
	}

	@Test
	void getExternalFluidHandlerDoesNotRelearnForTheStillLockedPeer() {
		try (TankAuthority storage = new TankAuthority()) {
			FilledLinkedPair pair = filledLockedPair(storage);
			pair.primary().toggleLock();

			IFluidHandler fluid = pair.peer().getExternalFluidHandler(Direction.NORTH);

			assertNotNull(fluid);
			assertTrue(FluidStack.matches(pair.water(), fluid.getFluidInTank(0)));
			assertExplicitEmptyMemory(storage.host);
		}
	}

	@Test
	void tickDoesNotRelearnForTheStillLockedPeer() {
		try (TankAuthority storage = new TankAuthority()) {
			FilledLinkedPair pair = filledLockedPair(storage);
			pair.primary().toggleLock();

			TankBlockEntity.tick(level, pair.peer().getBlockPos(), pair.peer());

			assertTrue(pair.peer().isLocked());
			assertStoredFluid(storage.host, pair.water());
			assertExplicitEmptyMemory(storage.host);
		}
	}

	@Test
	void bindLinkedStorageDoesNotRelearnForTheStillLockedPeerOnRebind() {
		try (TankAuthority storage = new TankAuthority()) {
			FilledLinkedPair pair = filledLockedPair(storage);
			pair.primary().toggleLock();
			LinkedStorageEndpointData endpoint = pair.peer().getLinkedStorageEndpointData();

			pair.peer().bindLinkedStorage(level, endpoint);

			assertEquals(endpoint, pair.peer().getLinkedStorageEndpointData());
			assertTrue(pair.peer().isLocked());
			assertStoredFluid(storage.host, pair.water());
			assertExplicitEmptyMemory(storage.host);
		}
	}

	private FilledLinkedPair filledLockedPair(TankAuthority storage) {
		LinkedStorageGroupManager manager = storage.authority.manager();
		LinkedStorageEndpointData primary = new LinkedStorageEndpointData(storage.id, storage.primary);
		LinkedStorageEndpointData second = manager.createSecondaryEndpoint(primary).orElseThrow();
		FluidStack water = rememberedWater();
		storage.host.getTankFluidHandler().fill(water, FluidAction.EXECUTE);
		BlockState state = ModBlocks.IRON_TANK.get().defaultBlockState();
		TankBlockEntity first = new TankBlockEntity(BlockPos.ZERO, state);
		first.setLevel(level);
		first.installSavedLock(true);
		first.bindLinkedStorage(level, primary);
		TankBlockEntity peer = new TankBlockEntity(BlockPos.ZERO.above(), state);
		peer.setLevel(level);
		peer.installSavedLock(true);
		peer.bindLinkedStorage(level, second);
		peer.onLoad();
		return new FilledLinkedPair(first, peer, water);
	}

	private static void assertExplicitEmptyMemory(TankStorageWrapper wrapper) {
		FluidMemorySettingsCategory memory = wrapper.getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class);
		assertTrue(memory.isInitialized());
		assertTrue(memory.getRemembered().isEmpty());
	}

	private record FilledLinkedPair(TankBlockEntity primary, TankBlockEntity peer, FluidStack water) {
	}

	private final class TankAuthority implements AutoCloseable {
		private final MockedStatic<LinkedStorageHostFactories> factories;
		private final ArgumentCaptor<SavedData.Factory<LinkedStorageGroupsSavedData>> factory = ArgumentCaptor.captor();
		private final LinkedStorageGroupsSavedData authority;
		private final TankLinkedStorageHostWrapper host;
		private final UUID id;
		private final UUID primary = UUID.randomUUID();

		private TankAuthority() {
			MinecraftServer server = mock(MinecraftServer.class);
			DimensionDataStorage storage = mock(DimensionDataStorage.class);
			when(level.getServer()).thenReturn(server);
			when(server.getLevel(Level.OVERWORLD)).thenReturn(level);
			when(level.getDataStorage()).thenReturn(storage);
			when(storage.computeIfAbsent(factory.capture(), anyString())).thenAnswer(invocation -> factory.getValue().constructor().get());
			factories = mockStatic(LinkedStorageHostFactories.class);
			ILinkedStorageHostFactory tankFactory = TankLinkedStorageHostWrapper::create;
			factories.when(() -> LinkedStorageHostFactories.get(TankLinkedStorageHostWrapper.FACTORY_ID)).thenReturn(Optional.of(tankFactory));
			authority = LinkedStorageGroupsSavedData.get(level);
			doReturn(authority).when(storage).computeIfAbsent(any(), anyString());
			id = authority.manager().createGroup(UUID.randomUUID(), primary, new LinkedStorageHostDescriptor(TankLinkedStorageHostWrapper.FACTORY_ID,
					TankLinkedStorageHostWrapper.carrier(TankTier.IRON, 1, Component.literal("Shared"), false)), new CompoundTag());
			host = (TankLinkedStorageHostWrapper) authority.manager().resolveVirtualHost(id).orElseThrow();
			host.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.PUMP_UPGRADE.get()));
		}

		private TankLinkedStorageHostWrapper reload() {
			CompoundTag persisted = authority.save(new CompoundTag(), level.registryAccess());
			LinkedStorageGroupsSavedData reloaded = factory.getValue().deserializer().apply(persisted, level.registryAccess());
			return (TankLinkedStorageHostWrapper) reloaded.manager().resolveVirtualHost(id).orElseThrow();
		}

		@Override
		public void close() {
			factories.close();
		}
	}

	@Test
	void tickInstalledPumpRejectsAnUnconfiguredLinkedTankLock() {
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		PumpFixture pump = installedPump(water);
		pump.primary().toggleLock();

		tickEndpoint(pump.primary(), 100);

		assertEquals(1000, pump.source().getFluidAmount());
		assertStoredFluid(pump.host(), FluidStack.EMPTY);
		assertTrue(rememberedFluid(pump.host()).isEmpty());
	}

	@Test
	void tickInstalledPumpRejectsDifferentComponentsRememberedByTheSecondary() {
		FluidStack offered = new FluidStack(Fluids.WATER, 1000);
		FluidStack remembered = namedFluid(offered);
		PumpFixture pump = installedPump(offered);
		rememberAtEndpoint(pump.secondary(), remembered);

		tickEndpoint(pump.primary(), 100);

		assertTrue(FluidStack.matches(offered, pump.source().getFluid()));
		assertStoredFluid(pump.host(), FluidStack.EMPTY);
		assertTrue(FluidStack.isSameFluidSameComponents(remembered, rememberedFluid(pump.host())));
	}

	@Test
	void tickInstalledPumpTransfersExactRememberedComponentsAtTheLinkedEndpoint() {
		FluidStack water = rememberedWater();
		PumpFixture pump = installedPump(water);
		rememberAtEndpoint(pump.secondary(), water);

		tickEndpoint(pump.primary(), 100);

		assertEquals(0, pump.source().getFluidAmount());
		assertStoredFluid(pump.host(), water);
		assertTrue(FluidStack.isSameFluidSameComponents(water, rememberedFluid(pump.host())));
	}

	@Test
	void tickInstalledPumpIgnoresTheSecondaryLockWithoutLearning() {
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		PumpFixture pump = installedPump(water);

		tickEndpoint(pump.primary(), 100);

		assertEquals(0, pump.source().getFluidAmount());
		assertStoredFluid(pump.host(), water);
		assertTrue(rememberedFluid(pump.host()).isEmpty());
	}

	private PumpFixture installedPump(FluidStack offered) {
		UpgradeEndpoints endpoints = installUpgrade(new ItemStack(ModItems.PUMP_UPGRADE.get()));
		TankLinkedStorageHostWrapper host = endpoints.host();
		PumpUpgradeWrapper pump = host.getUpgradeHandler().getTypeWrappers(ModItems.PUMP_UPGRADE.get().getType()).getFirst();
		pump.setInteractWithHand(false);
		pump.setInteractWithWorld(false);
		pump.setInteractWithFluidHandlers(true);
		BlockState state = ModBlocks.IRON_TANK.get().defaultBlockState();
		BlockPos sourcePos = BlockPos.ZERO.north();
		BlockEntity neighbor = mock(BlockEntity.class);
		when(level.getBlockEntity(sourcePos)).thenReturn(neighbor);
		when(neighbor.getLevel()).thenReturn(level);
		when(neighbor.getBlockPos()).thenReturn(sourcePos);
		when(neighbor.getBlockState()).thenReturn(state);
		FluidTank source = new FluidTank(1000);
		when(level.getCapability(Capabilities.FluidHandler.BLOCK, sourcePos, state, neighbor, Direction.SOUTH)).thenReturn(source);
		source.setFluid(offered.copy());
		return new PumpFixture(host, endpoints.primary(), endpoints.secondary(), source);
	}

	private record PumpFixture(TankLinkedStorageHostWrapper host, TankBlockEntity primary, TankBlockEntity secondary, FluidTank source) {
	}

	@Test
	void tickInstalledXpPumpLeavesPlayerXpUntouchedAtAnUnconfiguredLinkedLock() throws Exception {
		XpPumpFixture pump = installedXpPump();
		pump.primary().toggleLock();

		try (AutoCloseable ignored = bindExperienceTag()) {
			tickEndpoint(pump.primary(), 100);
		}

		verify(pump.player(), never()).giveExperiencePoints(anyInt());
		assertStoredFluid(pump.host(), FluidStack.EMPTY);
		assertTrue(rememberedFluid(pump.host()).isEmpty());
	}

	@Test
	void tickInstalledXpPumpLeavesPlayerXpUntouchedWhenTheSecondaryRemembersWater() throws Exception {
		XpPumpFixture pump = installedXpPump();
		FluidStack water = rememberedWater();
		rememberAtEndpoint(pump.secondary(), water);

		try (AutoCloseable ignored = bindExperienceTag()) {
			tickEndpoint(pump.primary(), 100);
		}

		verify(pump.player(), never()).giveExperiencePoints(anyInt());
		assertStoredFluid(pump.host(), FluidStack.EMPTY);
		assertTrue(FluidStack.isSameFluidSameComponents(water, rememberedFluid(pump.host())));
	}

	@Test
	void tickInstalledXpPumpStoresXpWithItsRememberedComponents() throws Exception {
		XpPumpFixture pump = installedXpPump();
		FluidStack namedXp = namedFluid(pump.xp());
		rememberAtEndpoint(pump.secondary(), namedXp);

		try (AutoCloseable ignored = bindExperienceTag()) {
			tickEndpoint(pump.primary(), 100);
		}

		verify(pump.player()).giveExperiencePoints(-pump.points());
		assertStoredFluid(pump.host(), namedXp);
		assertTrue(FluidStack.isSameFluidSameComponents(namedXp, rememberedFluid(pump.host())));
	}

	@Test
	void tickInstalledXpPumpIgnoresTheSecondaryLockWithoutLearning() throws Exception {
		XpPumpFixture pump = installedXpPump();

		try (AutoCloseable ignored = bindExperienceTag()) {
			tickEndpoint(pump.primary(), 100);
		}

		verify(pump.player()).giveExperiencePoints(-pump.points());
		assertStoredFluid(pump.host(), pump.xp());
		assertTrue(rememberedFluid(pump.host()).isEmpty());
	}

	private XpPumpFixture installedXpPump() {
		UpgradeEndpoints endpoints = installUpgrade(new ItemStack(ModItems.XP_PUMP_UPGRADE.get()));
		TankLinkedStorageHostWrapper host = endpoints.host();
		XpPumpUpgradeWrapper xpPump = host.getUpgradeHandler().getTypeWrappers(ModItems.XP_PUMP_UPGRADE.get().getType()).getFirst();
		xpPump.setLevel(0);
		xpPump.setMendItems(false);
		ServerPlayer player = mock(ServerPlayer.class);
		player.experienceLevel = 1;
		when(level.players()).thenReturn(List.of(player));
		int points = XpHelper.getExperienceForLevel(player.experienceLevel);
		return new XpPumpFixture(host, endpoints.primary(), endpoints.secondary(), player, points);
	}

	private record XpPumpFixture(TankLinkedStorageHostWrapper host, TankBlockEntity primary, TankBlockEntity secondary, ServerPlayer player, int points) {
		FluidStack xp() {
			return experienceFluid(points);
		}
	}

	@Test
	void tickInstalledMagnetLeavesTheOrbUntouchedAtAnUnconfiguredLinkedLock() throws Exception {
		MagnetFixture magnet = installedMagnet();
		magnet.primary().toggleLock();

		try (AutoCloseable ignored = bindExperienceTag()) {
			tickEndpoint(magnet.primary(), 100);
		}

		verify(level, never()).getEntitiesOfClass(eq(ExperienceOrb.class), any(), any());
		verify(magnet.orb(), never()).discard();
		assertEquals(1, magnet.orbCount().getInt(magnet.orb()));
		assertStoredFluid(magnet.host(), FluidStack.EMPTY);
		assertTrue(rememberedFluid(magnet.host()).isEmpty());
	}

	@Test
	void tickInstalledMagnetLeavesTheOrbUntouchedWhenTheSecondaryRemembersWater() throws Exception {
		MagnetFixture magnet = installedMagnet();
		FluidStack water = rememberedWater();
		rememberAtEndpoint(magnet.secondary(), water);

		try (AutoCloseable ignored = bindExperienceTag()) {
			tickEndpoint(magnet.primary(), 100);
		}

		verify(level, never()).getEntitiesOfClass(eq(ExperienceOrb.class), any(), any());
		verify(magnet.orb(), never()).discard();
		assertEquals(1, magnet.orbCount().getInt(magnet.orb()));
		assertStoredFluid(magnet.host(), FluidStack.EMPTY);
		assertTrue(FluidStack.isSameFluidSameComponents(water, rememberedFluid(magnet.host())));
	}

	@Test
	void tickInstalledMagnetStoresOrbXpWithItsRememberedComponents() throws Exception {
		MagnetFixture magnet = installedMagnet();
		FluidStack namedXp = namedFluid(magnet.xp());
		rememberAtEndpoint(magnet.secondary(), namedXp);

		try (AutoCloseable ignored = bindExperienceTag()) {
			tickEndpoint(magnet.primary(), 100);
		}

		verify(magnet.orb()).discard();
		assertStoredFluid(magnet.host(), namedXp);
		assertTrue(FluidStack.isSameFluidSameComponents(namedXp, rememberedFluid(magnet.host())));
	}

	@Test
	void tickInstalledMagnetIgnoresTheSecondaryLockWithoutLearning() throws Exception {
		MagnetFixture magnet = installedMagnet();

		try (AutoCloseable ignored = bindExperienceTag()) {
			tickEndpoint(magnet.primary(), 100);
		}

		verify(magnet.orb()).discard();
		assertStoredFluid(magnet.host(), magnet.xp());
		assertTrue(rememberedFluid(magnet.host()).isEmpty());
	}

	private MagnetFixture installedMagnet() throws ReflectiveOperationException {
		UpgradeEndpoints endpoints = installUpgrade(new ItemStack(ModItems.MAGNET_UPGRADE.get()));
		ExperienceOrb orb = mock(ExperienceOrb.class);
		int points = 7;
		Field orbCount = ExperienceOrb.class.getDeclaredField("count");
		orbCount.setAccessible(true);
		orbCount.setInt(orb, 1);
		when(orb.getValue()).thenReturn(points);
		when(orb.isAlive()).thenReturn(true);
		when(orb.getPersistentData()).thenReturn(new CompoundTag());
		when(level.getEntitiesOfClass(eq(ExperienceOrb.class), any(), any())).thenReturn(List.of(orb));
		return new MagnetFixture(endpoints.host(), endpoints.primary(), endpoints.secondary(), orb, orbCount, points);
	}

	private record MagnetFixture(TankLinkedStorageHostWrapper host, TankBlockEntity primary, TankBlockEntity secondary, ExperienceOrb orb, Field orbCount,
			int points) {
		FluidStack xp() {
			return experienceFluid(points);
		}
	}

	private static FluidStack experienceFluid(int points) {
		return new FluidStack(ModFluids.XP_STILL.get(), XpHelper.wholeExperienceToLiquid(points));
	}

	private static FluidStack namedFluid(FluidStack fluid) {
		FluidStack named = fluid.copy();
		named.set(DataComponents.CUSTOM_NAME, Component.literal("Remembered fluid"));
		return named;
	}

	private UpgradeEndpoints installUpgrade(ItemStack upgrade) {
		TankAuthority storage = new TankAuthority();
		upgradeAuthority = storage;
		storage.host.getUpgradeHandler().setStackInSlot(0, upgrade);
		LinkedStorageEndpointData primary = new LinkedStorageEndpointData(storage.id, storage.primary);
		LinkedStorageEndpointData secondary = storage.authority.manager().createSecondaryEndpoint(primary).orElseThrow();
		TankBlockEntity first = boundTank(BlockPos.ZERO, primary);
		TankBlockEntity peer = boundTank(BlockPos.ZERO.above(), secondary);
		peer.toggleLock();
		return new UpgradeEndpoints(storage.host, first, peer);
	}

	private TankBlockEntity boundTank(BlockPos pos, LinkedStorageEndpointData data) {
		TankBlockEntity endpoint = new TankBlockEntity(pos, ModBlocks.IRON_TANK.get().defaultBlockState());
		endpoint.setLevel(level);
		when(level.getBlockEntity(pos)).thenReturn(endpoint);
		endpoint.onLoad();
		endpoint.bindLinkedStorage(level, data);
		return endpoint;
	}

	private record UpgradeEndpoints(TankLinkedStorageHostWrapper host, TankBlockEntity primary, TankBlockEntity secondary) {
	}

	private void tickEndpoint(TankBlockEntity endpoint, long gameTime) {
		when(level.getGameTime()).thenReturn(gameTime);
		TankBlockEntity.tick(level, BlockPos.ZERO, endpoint);
	}

	private static void rememberAtEndpoint(TankBlockEntity endpoint, FluidStack fluid) {
		IFluidHandler playerView = endpoint.getLiveFluidAccess(true).orElseThrow();
		int filled = playerView.fill(fluid, FluidAction.EXECUTE);
		FluidStack drained = playerView.drain(fluid.getAmount(), FluidAction.EXECUTE);
		assertEquals(fluid.getAmount(), filled);
		assertTrue(FluidStack.matches(fluid, drained));
	}

	private static FluidStack rememberedFluid(TankStorageWrapper host) {
		return host.getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).getRemembered().copy();
	}

	private static AutoCloseable bindExperienceTag() throws ReflectiveOperationException {
		Holder.Reference<Fluid> holder = ModFluids.XP_STILL.get().builtInRegistryHolder();
		List<TagKey<Fluid>> original = holder.tags().toList();
		List<TagKey<Fluid>> tags = new ArrayList<>(original);
		tags.add(ModFluids.EXPERIENCE_TAG);
		Method bindTags = Holder.Reference.class.getDeclaredMethod("bindTags", Collection.class);
		bindTags.setAccessible(true);
		bindTags.invoke(holder, tags);
		return () -> bindTags.invoke(holder, original);
	}

	private static void assertStoredFluid(TankStorageWrapper host, FluidStack expected) {
		FluidStack stored = host.getTankFluidHandler().getFluidInTank(0);
		assertTrue(FluidStack.matches(expected, stored));
	}

	@Test
	void createUsesTheNestedClientCarrierAndCanonicalFluidForItemRendering() {
		HostFixture fixture = sharedHost();
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		tank.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(fixture.id, UUID.randomUUID()));
		tank.set(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT, true);
		CompoundTag descriptor = new CompoundTag();
		descriptor.putString(LinkedStorageHostDescriptor.FACTORY_ID_TAG, TankLinkedStorageHostWrapper.FACTORY_ID.toString());
		descriptor.put(LinkedStorageHostDescriptor.VIRTUAL_CARRIER_TAG, fixture.host.getVirtualCarrierSnapshot().orElseThrow());
		ClientLinkedStorageContents.updateHostDescriptor(fixture.id, descriptor);
		ClientLinkedStorageContents.updateContents(fixture.id, 1, fixture.contents.contents(), Component.literal("Shared"), 0, 2, 0);

		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(tank);

		assertEquals(96000, wrapper.getCapacity());
		assertEquals(50000, wrapper.getTankFluidHandler().getFluidInTank(0).getAmount());
		assertTrue(wrapper.getTankFluidHandler().getFluidInTank(0).is(Fluids.WATER));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "sophisticatedstorage:storage"})
	void createKeepsClientContentsUnresolvedWithoutATankHostDescriptor(String factoryId) {
		HostFixture fixture = sharedHost();
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		tank.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(fixture.id, UUID.randomUUID()));
		CompoundTag descriptor = new CompoundTag();
		descriptor.putString(LinkedStorageHostDescriptor.FACTORY_ID_TAG, factoryId);
		ClientLinkedStorageContents.updateHostDescriptor(fixture.id, descriptor);
		ClientLinkedStorageContents.updateContents(fixture.id, 1, fixture.contents.contents(), Component.literal("Shared"), 0, 2, 0);

		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(tank);

		assertEquals(TankTier.IRON.capacity(1, 1), wrapper.getCapacity());
		assertTrue(wrapper.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@ParameterizedTest
	@ValueSource(strings = {"sophisticatedstorage:storage", "sophisticatedbackpacks:backpack", "minecraft:chest"})
	void getCompatibilityRejectsOtherHostFamilies(String factoryId) {
		var adapter = new TankItemLinkedStorageEndpointAdapter();
		ItemStack tank = new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get());
		var descriptor = new LinkedStorageHostDescriptor(ResourceLocation.parse(factoryId), new CompoundTag());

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
		tank.set(ModDataComponents.TANK_HEIGHT, 5);

		LinkedStorageHostDescriptor descriptor = new TankItemLinkedStorageEndpointAdapter().createHostDescriptor(level, tank);

		assertEquals(TankLinkedStorageHostWrapper.FACTORY_ID, descriptor.factoryId());
		assertEquals(5, descriptor.virtualCarrier().getInt("height"));
	}

	@Test
	void getCompatibilityAcceptsAnEmptyTankOfAnotherTier() {
		var adapter = new TankItemLinkedStorageEndpointAdapter();
		LinkedStorageHostDescriptor descriptor = adapter.createHostDescriptor(level, new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get()));
		ItemStack tank = new ItemStack(ModBlocks.TANK_ITEM.get());

		Compatibility compatibility = adapter.getCompatibility(level, tank, descriptor);

		assertEquals(Compatibility.COMPATIBLE, compatibility);
	}

	@Test
	void getCompatibilityRejectsATankWithFluid() {
		PortableTank tank = portableTank();
		tank.wrapper().getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1234), FluidAction.EXECUTE);

		Compatibility result = tank.adapter().getCompatibility(level, tank.stack(), tank.descriptor());

		assertEquals(Compatibility.HAS_CONTENTS, result);
	}

	@Test
	void getCompatibilityRejectsATankWithAnUpgrade() {
		PortableTank tank = portableTank();
		tank.wrapper().getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.PUMP_UPGRADE.get()));

		Compatibility result = tank.adapter().getCompatibility(level, tank.stack(), tank.descriptor());

		assertEquals(Compatibility.HAS_CONTENTS, result);
	}

	@Test
	void getCompatibilityRejectsATankWithAContainer() {
		PortableTank tank = portableTank();
		tank.wrapper().getContainerInventory().setStackInSlot(0, new ItemStack(Items.BUCKET));

		Compatibility result = tank.adapter().getCompatibility(level, tank.stack(), tank.descriptor());

		assertEquals(Compatibility.HAS_CONTENTS, result);
	}

	@Test
	void getCompatibilityAcceptsATankAfterItsFluidIsDrained() {
		PortableTank tank = portableTank();
		tank.wrapper().getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1234), FluidAction.EXECUTE);
		tank.wrapper().getTankFluidHandler().drain(1234, FluidAction.EXECUTE);

		Compatibility result = tank.adapter().getCompatibility(level, tank.stack(), tank.descriptor());

		assertEquals(Compatibility.COMPATIBLE, result);
	}

	@Test
	void getCompatibilityAcceptsATankAfterItsUpgradeIsRemoved() {
		PortableTank tank = portableTank();
		tank.wrapper().getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.PUMP_UPGRADE.get()));
		tank.wrapper().getUpgradeHandler().setStackInSlot(0, ItemStack.EMPTY);

		Compatibility result = tank.adapter().getCompatibility(level, tank.stack(), tank.descriptor());

		assertEquals(Compatibility.COMPATIBLE, result);
	}

	@Test
	void getCompatibilityAcceptsATankAfterItsContainerIsRemoved() {
		PortableTank tank = portableTank();
		tank.wrapper().getContainerInventory().setStackInSlot(0, new ItemStack(Items.BUCKET));
		tank.wrapper().getContainerInventory().setStackInSlot(0, ItemStack.EMPTY);

		Compatibility result = tank.adapter().getCompatibility(level, tank.stack(), tank.descriptor());

		assertEquals(Compatibility.COMPATIBLE, result);
	}

	private PortableTank portableTank() {
		TankItemLinkedStorageEndpointAdapter adapter = new TankItemLinkedStorageEndpointAdapter();
		ItemStack stack = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		return new PortableTank(adapter, stack, adapter.createHostDescriptor(level, stack), new TankItemStorageWrapper(stack));
	}

	private record PortableTank(TankItemLinkedStorageEndpointAdapter adapter, ItemStack stack, LinkedStorageHostDescriptor descriptor,
			TankItemStorageWrapper wrapper) {
	}

	@Test
	void copyCanonicalContentsDoesNotAliasTheItemFluid() {
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		new TankItemStorageWrapper(tank).getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1234), FluidAction.EXECUTE);
		CompoundTag canonical = new TankItemLinkedStorageEndpointAdapter().copyCanonicalContents(level, tank);

		canonical.getCompound(StorageWrapper.CONTENTS_TAG).remove("tankFluid");

		assertEquals(1234, new TankItemStorageWrapper(tank).getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void createReloadsPersistedItemUpgrades() {
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		new TankItemStorageWrapper(tank).getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.PUMP_UPGRADE.get()));

		var restored = new TankItemStorageWrapper(tank);

		assertTrue(restored.getUpgradeHandler().getStackInSlot(0).is(ModItems.PUMP_UPGRADE));
	}

	@Test
	void createReloadsCanonicalFluidAndGroupIdentity() {
		HostFixture fixture = sharedHost();

		TankLinkedStorageHostWrapper restored = TankLinkedStorageHostWrapper.create(fixture.contents, fixture.host.getVirtualCarrierSnapshot().orElseThrow());

		assertEquals(50000, restored.getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(Optional.of(fixture.id), restored.getContentsUuid());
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
	void fillRejectsDifferentFluidAtAColdLockedLinkedEndpoint() {
		RememberedHost fixture = drainedLinkedHost();
		TankLinkedStorageHostWrapper restored = fixture.reload();
		IFluidHandler cold = restored.getFluidAccess(() -> true, false);

		int filled = cold.fill(new FluidStack(Fluids.LAVA, 1), FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertStoredFluid(restored, FluidStack.EMPTY);
	}

	@Test
	void fillSimulatesMatchingFluidAtAColdLockedLinkedEndpoint() {
		RememberedHost fixture = drainedLinkedHost();
		TankLinkedStorageHostWrapper restored = fixture.reload();
		IFluidHandler cold = restored.getFluidAccess(() -> true, false);

		int filled = cold.fill(new FluidStack(Fluids.WATER, 1), FluidAction.SIMULATE);

		assertEquals(1, filled);
		assertStoredFluid(restored, FluidStack.EMPTY);
	}

	@Test
	void fillSimulatesMatchingFluidThroughTheWarmLinkedViewAfterReload() {
		RememberedHost fixture = drainedLinkedHost();
		fixture.reload();

		int filled = fixture.warm().fill(new FluidStack(Fluids.WATER, 1), FluidAction.SIMULATE);

		assertEquals(1, filled);
		assertTrue(fixture.warm().getFluidInTank(0).isEmpty());
	}

	@Test
	void fillRejectsDifferentFluidInSimulationAtAnUnlockedLinkedEndpointWithSharedMemory() {
		TankLinkedStorageHostWrapper restored = drainedLinkedHost().reload();
		IFluidHandler unlocked = restored.getFluidAccess(() -> false, false);

		int filled = unlocked.fill(new FluidStack(Fluids.LAVA, 1), FluidAction.SIMULATE);

		assertEquals(0, filled);
		assertStoredFluid(restored, FluidStack.EMPTY);
	}

	@Test
	void fillRejectsFormerMemoryAtAStillLockedEndpointAfterAnotherUnlocks() {
		TankLinkedStorageHostWrapper restored = drainedLinkedHost().reload();
		IFluidHandler locked = restored.getFluidAccess(() -> true, false);
		restored.updateFluidLock(false);

		int filled = locked.fill(new FluidStack(Fluids.WATER, 1), FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertStoredFluid(restored, FluidStack.EMPTY);
	}

	@Test
	void fillRejectsFormerMemoryAfterRefreshingTheLinkedContents() {
		TankLinkedStorageHostWrapper restored = drainedLinkedHost().reload();
		IFluidHandler locked = restored.getFluidAccess(() -> true, false);
		restored.updateFluidLock(false);
		restored.onLinkedStorageContentsChanged();

		int filled = locked.fill(new FluidStack(Fluids.WATER, 1), FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertStoredFluid(restored, FluidStack.EMPTY);
	}

	private static RememberedHost drainedLinkedHost() {
		HostFixture fixture = sharedHost();
		CompoundTag carrier = TankLinkedStorageHostWrapper.carrier(TankTier.GOLD, 2, Component.literal("Resized"), true);
		fixture.host.onVirtualCarrierChanged(carrier);
		IFluidHandler endpoint = fixture.host.getFluidAccess(() -> true, false);
		fixture.host.updateFluidLock(true);
		endpoint.drain(50000, FluidAction.EXECUTE);

		return new RememberedHost(fixture.contents, carrier, endpoint);
	}

	private record RememberedHost(ILinkedStorageContents contents, CompoundTag carrier, IFluidHandler warm) {
		TankLinkedStorageHostWrapper reload() {
			return TankLinkedStorageHostWrapper.create(contents, carrier);
		}
	}

	private static HostFixture sharedHost() {
		var contents = mock(ILinkedStorageContents.class);
		UUID id = UUID.randomUUID();
		when(contents.contents()).thenReturn(new CompoundTag());
		when(contents.groupId()).thenReturn(id);
		TankLinkedStorageHostWrapper host = TankLinkedStorageHostWrapper.create(contents,
				TankLinkedStorageHostWrapper.carrier(TankTier.IRON, 3, Component.literal("Shared"), false));
		host.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
		host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 50000), FluidAction.EXECUTE);
		return new HostFixture(contents, id, host);
	}

	private record HostFixture(ILinkedStorageContents contents, UUID id, TankLinkedStorageHostWrapper host) {
	}
}
