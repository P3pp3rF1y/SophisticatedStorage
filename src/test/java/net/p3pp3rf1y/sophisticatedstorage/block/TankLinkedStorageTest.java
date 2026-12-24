package net.p3pp3rf1y.sophisticatedstorage.block;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.fluid.FluidStacksResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageFluidHandler;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.init.ModFluids;
import net.p3pp3rf1y.sophisticatedcore.inventory.ContainerContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ClientLinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageEndpointAdapter.Compatibility;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageHostFactory;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupsSavedData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageHostDescriptor;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageHostFactories;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.pump.PumpUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedcore.upgrades.xppump.XpPumpUpgradeWrapper;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedcore.util.ValueIOHelper;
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
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TankLinkedStorageTest {
	private MockedStatic<RegistryHelper> registry;
	private ServerLevel level;

	@Test
	void retainedLinkedItemCapabilityEnforcesSharedComponentsBeforeAndAfterLocalUnlock() {
		FluidStack remembered = namedFluid(new FluidStack(Fluids.WATER, 1000));
		HostFixture fixture = sharedHost();
		replaceFluid(fixture.host.getFluidAccess(() -> false, false), new FluidStack(Fluids.WATER, 50000), FluidStack.EMPTY);
		replaceFluid(fixture.host.getFluidAccess(() -> true, true), FluidStack.EMPTY, remembered);
		replaceFluid(fixture.host.getFluidAccess(() -> true, false), remembered, FluidStack.EMPTY);
		CompoundTag descriptor = new CompoundTag();
		descriptor.putString(LinkedStorageHostDescriptor.FACTORY_ID_TAG, TankLinkedStorageHostWrapper.FACTORY_ID.toString());
		descriptor.put(LinkedStorageHostDescriptor.VIRTUAL_CARRIER_TAG, fixture.host.getVirtualCarrierSnapshot().orElseThrow());
		ClientLinkedStorageContents.updateHostDescriptor(fixture.id, descriptor);
		ClientLinkedStorageContents.updateContents(fixture.id, 1, fixture.contents.contents(), Component.literal("Shared"), 0, 2, 0);
		ItemStack linked = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		linked.set(ModDataComponents.LOCKED, true);
		linked.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(fixture.id, UUID.randomUUID()));
		linked.set(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT, true);
		ResourceHandler<FluidResource> retained = TankItemStorageWrapper.getCapability(linked);
		assertNotNull(retained);

		assertLinkedItemAcceptsOnlyExactMemory(retained, remembered);
		linked.remove(ModDataComponents.LOCKED);
		assertLinkedItemAcceptsOnlyExactMemory(retained, remembered);
		assertTrue(fixture.contents.contents().tank().fluid().isEmpty());
		assertEquals(FluidResource.of(remembered), FluidResource.of(rememberedFluid(fixture.host)));
	}

	private static void assertLinkedItemAcceptsOnlyExactMemory(ResourceHandler<FluidResource> handler, FluidStack remembered) {
		try (Transaction tx = Transaction.openRoot()) {
			assertEquals(0, handler.insert(0, FluidResource.of(Fluids.WATER), 1000, tx));
			assertEquals(1000, handler.insert(0, FluidResource.of(remembered), 1000, tx));
		}
		assertEquals(0, handler.getAmountAsLong(0));
	}

	@Test
	void saveKeepsCachedUpgradeExtractionAfterAFluidSave() {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY)) {
			ItemStack pump = installPumpForSave(storage.host);
			UpgradeHandler cached = storage.host.getUpgradeHandler();
			FluidStack water = namedFluid(new FluidStack(Fluids.WATER, 1000));
			assertEquals(1000, insert(storage.host.getTankFluidHandler(), FluidResource.of(water), 1000));

			int extracted = extractUpgrade(cached, pump);
			TankLinkedStorageHostWrapper restored = storage.reload();

			assertEquals(1, extracted);
			assertTrue(restored.getUpgradeHandler().getStackInSlot(0).isEmpty());
			assertStoredFluid(restored, water);
		}
	}

	@Test
	void saveKeepsCachedUpgradeInsertionAfterAFluidSave() {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY)) {
			ItemStack pump = installPumpForSave(storage.host);
			UpgradeHandler cached = storage.host.getUpgradeHandler();
			FluidStack water = namedFluid(new FluidStack(Fluids.WATER, 1000));
			assertEquals(1000, insert(storage.host.getTankFluidHandler(), FluidResource.of(water), 1000));
			assertEquals(1, extractUpgrade(cached, pump));

			int inserted = insertCapacityUpgrade(cached);
			TankLinkedStorageHostWrapper restored = storage.reload();

			assertEquals(1, inserted);
			assertTrue(restored.getUpgradeHandler().getStackInSlot(0).isEmpty());
			assertTrue(restored.getUpgradeHandler().getStackInSlot(1).is(ModItems.STACK_UPGRADE_TIER_1.get()));
			assertStoredFluid(restored, water);
		}
	}

	@Test
	void saveKeepsCachedUpgradeExtractionAfterPartitionAndAFluidSave() {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY)) {
			ItemStack pump = installPumpForSave(storage.host);
			storage.host.applyPartition(storage.host.partitionContents(FluidStack.EMPTY, List.of(pump), true));
			UpgradeHandler cached = storage.host.getUpgradeHandler();
			FluidStack water = namedFluid(new FluidStack(Fluids.WATER, 1000));
			assertEquals(1000, insert(storage.host.getTankFluidHandler(), FluidResource.of(water), 1000));

			int extracted = extractUpgrade(cached, pump);
			TankLinkedStorageHostWrapper restored = storage.reload();

			assertEquals(1, extracted);
			assertTrue(restored.getUpgradeHandler().getStackInSlot(0).isEmpty());
			assertStoredFluid(restored, water);
		}
	}

	@Test
	void saveKeepsCachedUpgradeInsertionAfterPartitionAndAFluidSave() {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY)) {
			ItemStack pump = installPumpForSave(storage.host);
			storage.host.applyPartition(storage.host.partitionContents(FluidStack.EMPTY, List.of(pump), true));
			UpgradeHandler cached = storage.host.getUpgradeHandler();
			FluidStack water = namedFluid(new FluidStack(Fluids.WATER, 1000));
			assertEquals(1000, insert(storage.host.getTankFluidHandler(), FluidResource.of(water), 1000));
			assertEquals(1, extractUpgrade(cached, pump));

			int inserted = insertCapacityUpgrade(cached);
			TankLinkedStorageHostWrapper restored = storage.reload();

			assertEquals(1, inserted);
			assertTrue(restored.getUpgradeHandler().getStackInSlot(0).isEmpty());
			assertTrue(restored.getUpgradeHandler().getStackInSlot(1).is(ModItems.STACK_UPGRADE_TIER_1.get()));
			assertStoredFluid(restored, water);
		}
	}

	private static ItemStack installPumpForSave(TankLinkedStorageHostWrapper host) {
		ItemStack pump = new ItemStack(ModItems.PUMP_UPGRADE.get());
		host.getUpgradeHandler().setStackInSlot(0, pump);
		return pump;
	}

	private static int extractUpgrade(UpgradeHandler handler, ItemStack pump) {
		try (Transaction tx = Transaction.openRoot()) {
			int extracted = handler.extract(0, ItemResource.of(pump), 1, tx);
			tx.commit();
			return extracted;
		}
	}

	private static int insertCapacityUpgrade(UpgradeHandler handler) {
		try (Transaction tx = Transaction.openRoot()) {
			int inserted = handler.insert(1, ItemResource.of(new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get())), 1, tx);
			tx.commit();
			return inserted;
		}
	}

	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageLinkedCapabilitiesTest.bootstrapMinecraft();
		Fluids.WATER.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		Fluids.LAVA.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModBlocks.NETHERITE_TANK_ITEM.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModBlocks.IRON_TANK_ITEM.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModBlocks.TANK_ITEM.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModBlocks.CHEST_ITEM.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModItems.PUMP_UPGRADE.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModItems.XP_PUMP_UPGRADE.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModItems.MAGNET_UPGRADE.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModFluids.XP_STILL.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModItems.STACK_UPGRADE_TIER_1.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		Items.BUCKET.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		Items.POTION.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		DataComponentMap stackableContainers = DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64).build();
		Items.GLASS_BOTTLE.builtInRegistryHolder().bindComponents(stackableContainers);
		Items.EXPERIENCE_BOTTLE.builtInRegistryHolder().bindComponents(stackableContainers);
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
		ClientLinkedStorageContents.clear();
		registry.close();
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
		assertEquals(50000, wrapper.getTankFluidHandler().getAmountAsLong(0));
		assertEquals(FluidResource.of(Fluids.WATER), wrapper.getTankFluidHandler().getResource(0));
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
		assertEquals(0, wrapper.getTankFluidHandler().getAmountAsLong(0));
	}

	@ParameterizedTest
	@ValueSource(strings = {"sophisticatedstorage:storage", "sophisticatedbackpacks:backpack", "minecraft:chest"})
	void getCompatibilityRejectsOtherHostFamilies(String factoryId) {
		TankItemLinkedStorageEndpointAdapter adapter = new TankItemLinkedStorageEndpointAdapter();
		ItemStack tank = new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get());
		LinkedStorageHostDescriptor descriptor = new LinkedStorageHostDescriptor(Identifier.parse(factoryId), new CompoundTag());

		assertEquals(Compatibility.INCOMPATIBLE, adapter.getCompatibility(level, tank, descriptor));
	}

	@Test
	void supportsExcludesTankItemsFromTheGenericStorageAdapter() {
		assertFalse(new StorageItemLinkedStorageEndpointAdapter().supports(new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get())));
	}

	@Test
	void supportsRejectsOrdinaryStorageItems() {
		assertFalse(new TankItemLinkedStorageEndpointAdapter().supports(new ItemStack(ModBlocks.CHEST_ITEM.get())));
	}

	@Test
	void supportsRejectsStackedTankItems() {
		assertFalse(new TankItemLinkedStorageEndpointAdapter().supports(new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get(), 64)));
	}

	@Test
	void createHostDescriptorRetainsThePortableHeightAndTankFactory() {
		ItemStack tank = new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get());
		tank.set(ModDataComponents.TANK_HEIGHT, 5);

		LinkedStorageHostDescriptor descriptor = new TankItemLinkedStorageEndpointAdapter().createHostDescriptor(level, tank);

		assertEquals(TankLinkedStorageHostWrapper.FACTORY_ID, descriptor.factoryId());
		assertEquals(5, descriptor.virtualCarrier().getIntOr("height", 0));
	}

	@Test
	void getCompatibilityAcceptsAnEmptyTankOfAnotherTier() {
		TankItemLinkedStorageEndpointAdapter adapter = new TankItemLinkedStorageEndpointAdapter();
		LinkedStorageHostDescriptor descriptor = adapter.createHostDescriptor(level, new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get()));

		assertEquals(Compatibility.COMPATIBLE, adapter.getCompatibility(level, new ItemStack(ModBlocks.TANK_ITEM.get()), descriptor));
	}

	@ParameterizedTest
	@EnumSource(ContentsKind.class)
	void getCompatibilityRejectsPopulatedItems(ContentsKind kind) {
		TankItemLinkedStorageEndpointAdapter adapter = new TankItemLinkedStorageEndpointAdapter();
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		LinkedStorageHostDescriptor descriptor = adapter.createHostDescriptor(level, tank);
		populate(new TankItemStorageWrapper(tank), kind);

		assertEquals(Compatibility.HAS_CONTENTS, adapter.getCompatibility(level, tank, descriptor));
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
			case FLUID -> extract(wrapper.getTankFluidHandler(), 1234);
			case UPGRADE -> wrapper.getUpgradeHandler().setStackInSlot(0, ItemStack.EMPTY);
			case CONTAINER -> wrapper.getContainerInventory().set(0, ItemResource.EMPTY, 0);
		}

		assertEquals(Compatibility.COMPATIBLE, adapter.getCompatibility(level, tank, descriptor));
	}

	@Test
	void copyCanonicalContentsDoesNotAliasTheItemFluid() {
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		populate(new TankItemStorageWrapper(tank), ContentsKind.FLUID);
		ContainerContents canonical = new TankItemLinkedStorageEndpointAdapter().copyCanonicalContents(level, tank);

		canonical.tank().setFluid(net.neoforged.neoforge.fluids.FluidStack.EMPTY);

		assertEquals(1234, new TankItemStorageWrapper(tank).getTankFluidHandler().getAmountAsLong(0));
	}

	@Test
	void createReloadsPersistedItemUpgrades() {
		ItemStack tank = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
		populate(new TankItemStorageWrapper(tank), ContentsKind.UPGRADE);

		TankItemStorageWrapper restored = new TankItemStorageWrapper(tank);

		assertTrue(restored.getUpgradeHandler().getStackInSlot(0).is(ModItems.PUMP_UPGRADE));
	}

	@Test
	void createReloadsCanonicalFluidAndGroupIdentity() {
		HostFixture fixture = sharedHost();

		TankLinkedStorageHostWrapper restored = TankLinkedStorageHostWrapper.create(fixture.contents, fixture.host.getVirtualCarrierSnapshot().orElseThrow());

		assertEquals(50000, restored.getTankFluidHandler().getAmountAsLong(0));
		assertEquals(Optional.of(fixture.id), restored.getContentsUuid());
	}

	@Test
	void onVirtualCarrierChangedUpdatesCapacityWithoutLosingCanonicalFluid() {
		HostFixture fixture = sharedHost();
		CompoundTag carrier = TankLinkedStorageHostWrapper.carrier(TankTier.GOLD, 2, Component.literal("Resized"), true);

		fixture.host.onVirtualCarrierChanged(carrier);

		assertEquals(128000, fixture.host.getCapacity());
		assertEquals(50000, fixture.host.getTankFluidHandler().getAmountAsLong(0));
		assertEquals(Optional.of(fixture.id), fixture.host.getContentsUuid());
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void fillThroughALockedEndpointAcceptsOnlyTheExistingFluid(boolean matching) {
		HostFixture fixture = sharedHost();
		fixture.host.onVirtualCarrierChanged(TankLinkedStorageHostWrapper.carrier(TankTier.GOLD, 2, Component.literal("Resized"), true));
		IStorageFluidHandler endpoint = fixture.host.getFluidAccess(() -> true, false);
		clearInvocations(fixture.contents);

		int filled = insert(endpoint, FluidResource.of(matching ? Fluids.WATER : Fluids.LAVA), 1000);

		assertEquals(matching ? 1000 : 0, filled);
		assertEquals(matching ? 51000 : 50000, fixture.host.getTankFluidHandler().getAmountAsLong(0));
		if (matching) {
			verify(fixture.contents, atLeastOnce()).markChanged();
		}
	}

	@Test
	void drainThroughALockedEndpointRemovesAllMatchingFluid() {
		HostFixture fixture = sharedHost();
		fixture.host.onVirtualCarrierChanged(TankLinkedStorageHostWrapper.carrier(TankTier.GOLD, 2, Component.literal("Resized"), true));
		IStorageFluidHandler endpoint = fixture.host.getFluidAccess(() -> true, false);
		insert(endpoint, FluidResource.of(Fluids.WATER), 1000);

		int extracted = extract(endpoint, 51000);

		assertEquals(51000, extracted);
		assertTrue(fixture.host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void fillRejectsAnEmptyLockedEndpointAfterDraining() {
		HostFixture fixture = sharedHost();
		fixture.host.onVirtualCarrierChanged(TankLinkedStorageHostWrapper.carrier(TankTier.GOLD, 2, Component.literal("Resized"), true));
		IStorageFluidHandler endpoint = fixture.host.getFluidAccess(() -> true, false);
		extract(endpoint, 50000);

		int inserted = insert(endpoint, FluidResource.of(Fluids.WATER), 1);

		assertEquals(0, inserted);
		assertTrue(fixture.host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void committedPlayerTransferPersistsFluidAndMemoryToTheCapturedAuthority() {
		ILinkedStorageContents contents = mock(ILinkedStorageContents.class);
		ContainerContents original = new ContainerContents();
		ContainerContents replacement = new ContainerContents();
		when(contents.contents()).thenReturn(original);
		TankLinkedStorageHostWrapper host = TankLinkedStorageHostWrapper.create(contents,
				TankLinkedStorageHostWrapper.carrier(TankTier.IRON, 1, Component.literal("Shared"), true));
		IStorageFluidHandler access = host.getFluidAccess(() -> true, true);
		FluidStack namedWater = new FluidStack(Fluids.WATER, 1);
		namedWater.set(DataComponents.CUSTOM_NAME, Component.literal("Remember exactly"));
		FluidResource expected = FluidResource.of(namedWater);

		try (Transaction tx = Transaction.openRoot()) {
			assertEquals(1000, access.insert(0, expected, 1000, tx, true));
			assertTrue(original.tank().fluid().isEmpty());
			assertFalse(original.settings().categories().containsKey(FluidMemorySettingsCategory.NAME));
		}
		assertTrue(original.tank().fluid().isEmpty());
		assertFalse(original.settings().categories().containsKey(FluidMemorySettingsCategory.NAME));

		try (Transaction tx = Transaction.openRoot()) {
			assertEquals(1000, access.insert(0, expected, 1000, tx, true));
			when(contents.contents()).thenReturn(replacement);
			host.onLinkedStorageContentsChanged();
			tx.commit();
		}

		assertEquals(1000, original.tank().fluid().getAmount());
		assertEquals(expected, FluidResource.of(original.tank().fluid()));
		FluidMemorySettingsCategory.Data memory = assertInstanceOf(FluidMemorySettingsCategory.Data.class,
				original.settings().categories().get(FluidMemorySettingsCategory.NAME));
		assertEquals(expected, FluidResource.of(memory.getRemembered().copy()));
		assertTrue(replacement.tank().fluid().isEmpty());
		assertFalse(replacement.settings().categories().containsKey(FluidMemorySettingsCategory.NAME));
	}

	@Test
	void tickInstalledPumpRejectsAnUnconfiguredLinkedTankLock() {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY)) {
			FluidStack offered = new FluidStack(Fluids.WATER, 1000);
			PumpFixture pump = installedPump(storage, offered);
			pump.endpoints().primary().toggleLock();

			tickEndpoint(pump.endpoints().primary());

			assertEquals(1000, pump.source().getAmountAsInt(0));
			assertEquals(FluidResource.of(offered), pump.source().getResource(0));
			assertStoredFluid(storage.host, FluidStack.EMPTY);
			assertTrue(rememberedFluid(storage.host).isEmpty());
		}
	}

	@Test
	void tickInstalledPumpRejectsDifferentComponentsRememberedByTheSecondary() {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY)) {
			FluidStack offered = new FluidStack(Fluids.WATER, 1000);
			FluidStack remembered = namedFluid(offered);
			PumpFixture pump = installedPump(storage, offered);
			rememberAtEndpoint(pump.endpoints().secondary(), remembered);

			tickEndpoint(pump.endpoints().primary());

			assertEquals(1000, pump.source().getAmountAsInt(0));
			assertEquals(FluidResource.of(offered), pump.source().getResource(0));
			assertStoredFluid(storage.host, FluidStack.EMPTY);
			assertTrue(FluidStack.isSameFluidSameComponents(remembered, rememberedFluid(storage.host)));
		}
	}

	@Test
	void tickInstalledPumpTransfersExactRememberedComponentsAtTheLinkedEndpoint() {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY)) {
			FluidStack water = namedFluid(new FluidStack(Fluids.WATER, 1000));
			PumpFixture pump = installedPump(storage, water);
			rememberAtEndpoint(pump.endpoints().secondary(), water);

			tickEndpoint(pump.endpoints().primary());

			assertEquals(0, pump.source().getAmountAsInt(0));
			assertStoredFluid(storage.host, water);
			assertTrue(FluidStack.isSameFluidSameComponents(water, rememberedFluid(storage.host)));
		}
	}

	@Test
	void tickInstalledPumpIgnoresTheSecondaryLockWithoutLearning() {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY)) {
			FluidStack water = new FluidStack(Fluids.WATER, 1000);
			PumpFixture pump = installedPump(storage, water);

			tickEndpoint(pump.endpoints().primary());

			assertEquals(0, pump.source().getAmountAsInt(0));
			assertStoredFluid(storage.host, water);
			assertTrue(rememberedFluid(storage.host).isEmpty());
		}
	}

	private PumpFixture installedPump(TankAuthority storage, FluidStack offered) {
		UpgradeEndpoints endpoints = storage.install(ModItems.PUMP_UPGRADE.get());
		PumpUpgradeWrapper pump = storage.host.getUpgradeHandler().getTypeWrappers(ModItems.PUMP_UPGRADE.get().getType()).getFirst();
		pump.setInteractWithHand(false);
		pump.setInteractWithWorld(false);
		pump.setInteractWithFluidHandlers(true);
		BlockState state = endpoints.primary().getBlockState();
		BlockPos sourcePos = BlockPos.ZERO.north();
		BlockEntity neighbor = mock(BlockEntity.class);
		when(level.getBlockEntity(sourcePos)).thenReturn(neighbor);
		when(neighbor.getLevel()).thenReturn(level);
		when(neighbor.getBlockPos()).thenReturn(sourcePos);
		when(neighbor.getBlockState()).thenReturn(state);
		FluidStacksResourceHandler source = new FluidStacksResourceHandler(1, 1000);
		when(level.getCapability(Capabilities.Fluid.BLOCK, sourcePos, state, neighbor, Direction.SOUTH)).thenReturn(source);
		source.set(0, FluidResource.of(offered), offered.getAmount());
		return new PumpFixture(endpoints, source);
	}

	private record PumpFixture(UpgradeEndpoints endpoints, FluidStacksResourceHandler source) {
	}

	@Test
	void tickInstalledXpPumpLeavesPlayerXpUntouchedAtAnUnconfiguredLinkedLock() throws Exception {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY); AutoCloseable tags = bindExperienceTag()) {
			XpPumpFixture pump = installedXpPump(storage);
			pump.endpoints().primary().toggleLock();

			tickEndpoint(pump.endpoints().primary());

			verify(pump.player(), never()).giveExperiencePoints(anyInt());
			assertStoredFluid(storage.host, FluidStack.EMPTY);
			assertTrue(rememberedFluid(storage.host).isEmpty());
		}
	}

	@Test
	void tickInstalledXpPumpLeavesPlayerXpUntouchedWhenTheSecondaryRemembersWater() throws Exception {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY); AutoCloseable tags = bindExperienceTag()) {
			XpPumpFixture pump = installedXpPump(storage);
			FluidStack water = namedFluid(new FluidStack(Fluids.WATER, 1000));
			rememberAtEndpoint(pump.endpoints().secondary(), water);

			tickEndpoint(pump.endpoints().primary());

			verify(pump.player(), never()).giveExperiencePoints(anyInt());
			assertStoredFluid(storage.host, FluidStack.EMPTY);
			assertTrue(FluidStack.isSameFluidSameComponents(water, rememberedFluid(storage.host)));
		}
	}

	@Test
	void tickInstalledXpPumpStoresXpWithItsRememberedComponents() throws Exception {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY); AutoCloseable tags = bindExperienceTag()) {
			XpPumpFixture pump = installedXpPump(storage);
			FluidStack namedXp = namedFluid(pump.xp());
			rememberAtEndpoint(pump.endpoints().secondary(), namedXp);

			tickEndpoint(pump.endpoints().primary());

			verify(pump.player()).giveExperiencePoints(-pump.points());
			assertStoredFluid(storage.host, namedXp);
			assertTrue(FluidStack.isSameFluidSameComponents(namedXp, rememberedFluid(storage.host)));
		}
	}

	@Test
	void tickInstalledXpPumpIgnoresTheSecondaryLockWithoutLearning() throws Exception {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY); AutoCloseable tags = bindExperienceTag()) {
			XpPumpFixture pump = installedXpPump(storage);

			tickEndpoint(pump.endpoints().primary());

			verify(pump.player()).giveExperiencePoints(-pump.points());
			assertStoredFluid(storage.host, pump.xp());
			assertTrue(rememberedFluid(storage.host).isEmpty());
		}
	}

	private XpPumpFixture installedXpPump(TankAuthority storage) {
		UpgradeEndpoints endpoints = storage.install(ModItems.XP_PUMP_UPGRADE.get());
		XpPumpUpgradeWrapper pump = storage.host.getUpgradeHandler().getTypeWrappers(ModItems.XP_PUMP_UPGRADE.get().getType()).getFirst();
		pump.setLevel(0);
		pump.setMendItems(false);
		ServerPlayer player = mock(ServerPlayer.class);
		player.experienceLevel = 1;
		when(level.players()).thenReturn(List.of(player));
		return new XpPumpFixture(endpoints, player, XpHelper.getExperienceForLevel(player.experienceLevel));
	}

	private record XpPumpFixture(UpgradeEndpoints endpoints, ServerPlayer player, int points) {
		FluidStack xp() {
			return experienceFluid(points);
		}
	}

	@Test
	void tickInstalledMagnetLeavesTheOrbUntouchedAtAnUnconfiguredLinkedLock() throws Exception {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY); AutoCloseable tags = bindExperienceTag()) {
			MagnetFixture magnet = installedMagnet(storage);
			magnet.endpoints().primary().toggleLock();

			tickEndpoint(magnet.endpoints().primary());

			verify(level, never()).getEntitiesOfClass(eq(ExperienceOrb.class), any(), any());
			assertFalse(magnet.orb().isRemoved());
			assertEquals(1, magnet.orbCount().getInt(magnet.orb()));
			assertEquals(magnet.points(), magnet.orb().getValue());
			assertStoredFluid(storage.host, FluidStack.EMPTY);
			assertTrue(rememberedFluid(storage.host).isEmpty());
		}
	}

	@Test
	void tickInstalledMagnetLeavesTheOrbUntouchedWhenTheSecondaryRemembersWater() throws Exception {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY); AutoCloseable tags = bindExperienceTag()) {
			MagnetFixture magnet = installedMagnet(storage);
			FluidStack water = namedFluid(new FluidStack(Fluids.WATER, 1000));
			rememberAtEndpoint(magnet.endpoints().secondary(), water);

			tickEndpoint(magnet.endpoints().primary());

			verify(level, never()).getEntitiesOfClass(eq(ExperienceOrb.class), any(), any());
			assertFalse(magnet.orb().isRemoved());
			assertEquals(1, magnet.orbCount().getInt(magnet.orb()));
			assertEquals(magnet.points(), magnet.orb().getValue());
			assertStoredFluid(storage.host, FluidStack.EMPTY);
			assertTrue(FluidStack.isSameFluidSameComponents(water, rememberedFluid(storage.host)));
		}
	}

	@Test
	void tickInstalledMagnetStoresOrbXpWithItsRememberedComponents() throws Exception {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY); AutoCloseable tags = bindExperienceTag()) {
			MagnetFixture magnet = installedMagnet(storage);
			FluidStack namedXp = namedFluid(magnet.xp());
			rememberAtEndpoint(magnet.endpoints().secondary(), namedXp);

			tickEndpoint(magnet.endpoints().primary());

			assertTrue(magnet.orb().isRemoved());
			assertStoredFluid(storage.host, namedXp);
			assertTrue(FluidStack.isSameFluidSameComponents(namedXp, rememberedFluid(storage.host)));
		}
	}

	@Test
	void tickInstalledMagnetIgnoresTheSecondaryLockWithoutLearning() throws Exception {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY); AutoCloseable tags = bindExperienceTag()) {
			MagnetFixture magnet = installedMagnet(storage);

			tickEndpoint(magnet.endpoints().primary());

			assertTrue(magnet.orb().isRemoved());
			assertStoredFluid(storage.host, magnet.xp());
			assertTrue(rememberedFluid(storage.host).isEmpty());
		}
	}

	private MagnetFixture installedMagnet(TankAuthority storage) throws ReflectiveOperationException {
		UpgradeEndpoints endpoints = storage.install(ModItems.MAGNET_UPGRADE.get());
		ExperienceOrb orb = new ExperienceOrb(EntityTypes.EXPERIENCE_ORB, level);
		int points = 7;
		orb.setValue(points);
		Field orbCount = ExperienceOrb.class.getDeclaredField("count");
		orbCount.setAccessible(true);
		when(level.getEntitiesOfClass(eq(ExperienceOrb.class), any(), any())).thenReturn(List.of(orb));
		return new MagnetFixture(endpoints, orb, orbCount, points);
	}

	private record MagnetFixture(UpgradeEndpoints endpoints, ExperienceOrb orb, Field orbCount, int points) {
		FluidStack xp() {
			return experienceFluid(points);
		}
	}

	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void attachmentPublishesCurrentExactMemoryOnlyWhileCapabilityIsStillClosed(boolean primary) {
		FluidStack original = namedFluid(new FluidStack(Fluids.WATER, 1000));
		FluidStack current = original.copy();
		current.set(DataComponents.CUSTOM_NAME, Component.literal("Current host fluid"));
		FluidStack initiallyStored = primary ? current : original;
		try (TankAuthority storage = new TankAuthority(initiallyStored)) {
			LinkedStorageEndpointData endpoint = primary ? storage.primary : storage.secondary();
			TankBlockEntity restored = savedLockedTank(endpoint);
			List<FluidStack> notifications = new ArrayList<>();
			List<IStorageFluidHandler> capabilities = new ArrayList<>();
			List<Boolean> descriptorLocks = new ArrayList<>();
			storage.authority.manager().subscribeToGroupChanges(endpoint.groupId(), () -> {
				capabilities.add(restored.getExternalFluidHandler(null));
				notifications.add(rememberedFluid(storage.host));
				descriptorLocks
						.add(storage.authority.manager().getHostDescriptor(endpoint.groupId()).orElseThrow().virtualCarrier().getBooleanOr("locked", false));
			});
			restored.setLevel(level);
			restored.setLevel(level);
			assertTrue(notifications.isEmpty());
			verify(level, never()).sendBlockUpdated(any(), any(), any(), anyInt());
			assertNull(restored.getExternalFluidHandler(null));
			assertFalse(storage.host.getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).isInitialized());
			assertEquals(FluidResource.of(initiallyStored), restored.getStorageWrapper().getTankFluidHandler().getResource(0));
			if (!primary) {
				IStorageFluidHandler unfiltered = storage.host.getFluidAccess(() -> false, false);
				replaceFluid(unfiltered, original, current);
			}
			notifications.clear();
			capabilities.clear();
			descriptorLocks.clear();
			storage.authority.setDirty(false);

			restored.onLoad();

			if (primary) {
				assertTrue(descriptorLocks.size() >= 2);
				assertTrue(descriptorLocks.stream().allMatch(Boolean::booleanValue));
			} else {
				assertEquals(List.of(false), descriptorLocks);
			}
			assertTrue(capabilities.stream().allMatch(capability -> capability == null));
			assertTrue(notifications.stream().allMatch(memory -> FluidStack.matches(current.copyWithAmount(1), memory)));
			assertTrue(storage.authority.isDirty());
			IStorageFluidHandler external = restored.getExternalFluidHandler(null);
			assertNotNull(external);
			assertEquals(FluidResource.of(current), external.getResource(0));
			assertEquals(current.getAmount(), external.getAmountAsInt(0));
		}
	}

	@Test
	void onLoadLeavesExplicitlyEmptyLinkedMemoryUntouched() {
		FluidStack water = namedFluid(new FluidStack(Fluids.WATER, 1000));
		try (TankAuthority storage = new TankAuthority(water)) {
			UpgradeEndpoints endpoints = filledLockedPair(storage);
			LinkedStorageEndpointData endpoint = endpoints.secondary().getLinkedStorageEndpointData();
			endpoints.primary().toggleLock();
			assertFalse(endpoints.primary().isLocked());
			assertTrue(endpoints.secondary().isLocked());
			assertExplicitEmptyMemory(storage.host);
			endpoints.secondary().onChunkUnloaded();
			TankBlockEntity restored = savedLockedTank(BlockPos.ZERO.above(), endpoint);
			restored.setLevel(level);
			assertExplicitEmptyMemory(storage.host);
			Runnable observer = mock(Runnable.class);
			storage.authority.manager().subscribeToGroupChanges(endpoint.groupId(), observer);

			restored.onLoad();

			verifyNoInteractions(observer);
			assertEquals(endpoint, restored.getLinkedStorageEndpointData());
			assertTrue(restored.isLocked());
			IStorageFluidHandler external = restored.getExternalFluidHandler(null);
			assertNotNull(external);
			assertEquals(FluidResource.of(water), external.getResource(0));
			assertEquals(water.getAmount(), external.getAmountAsInt(0));
			assertStoredFluid(storage.host, water);
			assertExplicitEmptyMemory(storage.host);
		}
	}

	@Test
	void bindLinkedStorageDoesNotRelearnForTheStillLockedPeerOnRebind() {
		FluidStack water = namedFluid(new FluidStack(Fluids.WATER, 1000));
		try (TankAuthority storage = new TankAuthority(water)) {
			UpgradeEndpoints endpoints = filledLockedPair(storage);
			LinkedStorageEndpointData endpoint = endpoints.secondary().getLinkedStorageEndpointData();
			endpoints.primary().toggleLock();
			assertFalse(endpoints.primary().isLocked());
			assertTrue(endpoints.secondary().isLocked());
			assertExplicitEmptyMemory(storage.host);

			assertTrue(endpoints.secondary().bindLinkedStorage(level, endpoint));

			assertEquals(endpoint, endpoints.secondary().getLinkedStorageEndpointData());
			assertTrue(endpoints.secondary().isLocked());
			assertStoredFluid(storage.host, water);
			assertExplicitEmptyMemory(storage.host);
		}
	}

	@Test
	void replacementBindingAlonePublishesHandlerInvalidation() {
		try (TankAuthority storage = new TankAuthority(FluidStack.EMPTY)) {
			LinkedStorageEndpointData replacement = storage.createGroup(namedFluid(new FluidStack(Fluids.WATER, 1000)));
			TankBlockEntity tank = boundTank(BlockPos.ZERO, storage.primary);
			ItemStack stack = new ItemStack(ModBlocks.IRON_TANK_ITEM.get());
			stack.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, replacement);
			stack.set(ModDataComponents.LOCKED, true);
			tank.restoreStack(stack);
			clearInvocations(level);

			storage.authority.manager().resolveContents(storage.primary.groupId()).orElseThrow().onHandlersInvalidated();
			verify(level, never()).sendBlockUpdated(eq(BlockPos.ZERO), any(), any(), anyInt());
			storage.authority.manager().resolveContents(replacement.groupId()).orElseThrow().onHandlersInvalidated();
			verify(level).sendBlockUpdated(eq(BlockPos.ZERO), any(), any(), anyInt());
		}
	}

	private void tickEndpoint(TankBlockEntity endpoint) {
		when(level.getGameTime()).thenReturn(100L);
		TankBlockEntity.tick(level, BlockPos.ZERO, endpoint);
	}

	private TankBlockEntity boundTank(BlockPos pos, LinkedStorageEndpointData endpoint) {
		TankBlockEntity tank = new TankBlockEntity(pos, ModBlocks.IRON_TANK.get().defaultBlockState());
		when(level.getBlockEntity(pos)).thenReturn(tank);
		tank.setLevel(level);
		tank.onLoad();
		assertTrue(tank.bindLinkedStorage(level, endpoint));
		return tank;
	}

	private TankBlockEntity savedLockedTank(LinkedStorageEndpointData endpoint) {
		return savedLockedTank(BlockPos.ZERO, endpoint);
	}

	private TankBlockEntity savedLockedTank(BlockPos pos, LinkedStorageEndpointData endpoint) {
		TankBlockEntity tank = new TankBlockEntity(pos, ModBlocks.IRON_TANK.get().defaultBlockState());
		when(level.getBlockEntity(pos)).thenReturn(tank);
		CompoundTag saved = new CompoundTag();
		CompoundTag endpointTag = new CompoundTag();
		endpointTag.put("groupId", UUIDUtil.CODEC.encodeStart(NbtOps.INSTANCE, endpoint.groupId()).getOrThrow());
		endpointTag.put("endpointId", UUIDUtil.CODEC.encodeStart(NbtOps.INSTANCE, endpoint.endpointId()).getOrThrow());
		saved.put("linkedStorageEndpoint", endpointTag);
		saved.putBoolean("locked", true);
		tank.loadAdditional(ValueIOHelper.inputFromCompoundTag(level.registryAccess(), saved));
		return tank;
	}

	private UpgradeEndpoints filledLockedPair(TankAuthority storage) {
		TankBlockEntity primary = boundTank(BlockPos.ZERO, storage.primary);
		TankBlockEntity secondary = boundTank(BlockPos.ZERO.above(), storage.secondary());
		primary.toggleLock();
		secondary.toggleLock();
		assertTrue(FluidStack.matches(storage.host.getTankFluidHandler().getFluidInTank(0).copyWithAmount(1), rememberedFluid(storage.host)));
		return new UpgradeEndpoints(primary, secondary);
	}

	private static void rememberAtEndpoint(TankBlockEntity endpoint, FluidStack fluid) {
		IStorageFluidHandler player = endpoint.getLiveFluidAccess(true).orElseThrow();
		replaceFluid(player, FluidStack.EMPTY, fluid);
		replaceFluid(player, fluid, FluidStack.EMPTY);
	}

	private static void assertExplicitEmptyMemory(TankStorageWrapper host) {
		FluidMemorySettingsCategory memory = host.getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class);
		assertTrue(memory.isInitialized());
		assertTrue(memory.getRemembered().isEmpty());
	}

	private static void replaceFluid(IStorageFluidHandler handler, FluidStack from, FluidStack to) {
		try (Transaction tx = Transaction.openRoot()) {
			if (!from.isEmpty()) {
				assertEquals(from.getAmount(), handler.extract(0, FluidResource.of(from), from.getAmount(), tx, true));
			}
			if (!to.isEmpty()) {
				assertEquals(to.getAmount(), handler.insert(0, FluidResource.of(to), to.getAmount(), tx, true));
			}
			tx.commit();
		}
	}

	private static void assertStoredFluid(TankStorageWrapper host, FluidStack fluid) {
		assertTrue(FluidStack.matches(fluid, host.getTankFluidHandler().getFluidInTank(0)));
	}

	private static FluidStack rememberedFluid(TankStorageWrapper host) {
		return host.getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).getRemembered().copy();
	}

	private static FluidStack experienceFluid(int points) {
		return new FluidStack(ModFluids.XP_STILL.get(), XpHelper.wholeExperienceToLiquid(points));
	}

	private static FluidStack namedFluid(FluidStack fluid) {
		FluidStack named = fluid.copy();
		named.set(DataComponents.CUSTOM_NAME, Component.literal("Remembered fluid"));
		return named;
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

	private record UpgradeEndpoints(TankBlockEntity primary, TankBlockEntity secondary) {
	}

	private final class TankAuthority implements AutoCloseable {
		private final MockedStatic<LinkedStorageHostFactories> factories;
		private final SavedDataType<LinkedStorageGroupsSavedData> type;
		private final LinkedStorageGroupsSavedData authority;
		private final LinkedStorageEndpointData primary;
		private final TankLinkedStorageHostWrapper host;

		private TankAuthority(FluidStack fluid) {
			MinecraftServer server = mock(MinecraftServer.class);
			SavedDataStorage storage = mock(SavedDataStorage.class);
			when(level.getServer()).thenReturn(server);
			when(server.getLevel(Level.OVERWORLD)).thenReturn(level);
			when(server.getWorldPath(any())).thenReturn(Path.of(System.getProperty("java.io.tmpdir")));
			when(level.getDataStorage()).thenReturn(storage);
			when(storage.computeIfAbsent(any())).thenAnswer(invocation -> {
				SavedDataType<LinkedStorageGroupsSavedData> savedDataType = invocation.getArgument(0);
				return savedDataType.factory().create(level);
			});
			authority = LinkedStorageGroupsSavedData.get(level);
			ArgumentCaptor<SavedDataType<LinkedStorageGroupsSavedData>> typeCaptor = ArgumentCaptor.captor();
			verify(storage).computeIfAbsent(typeCaptor.capture());
			type = typeCaptor.getValue();
			doReturn(authority).when(storage).get(any());
			factories = mockStatic(LinkedStorageHostFactories.class);
			factories.when(() -> LinkedStorageHostFactories.get(TankLinkedStorageHostWrapper.FACTORY_ID))
					.thenReturn(Optional.<ILinkedStorageHostFactory>of(TankLinkedStorageHostWrapper::create));
			primary = createGroup(fluid);
			host = (TankLinkedStorageHostWrapper) authority.manager().resolveVirtualHost(primary, true).orElseThrow();
		}

		private TankLinkedStorageHostWrapper reload() {
			RegistryOps<Tag> ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
			Codec<LinkedStorageGroupsSavedData> codec = type.codecFactory().create(level);
			Tag persisted = codec.encodeStart(ops, authority).getOrThrow();
			LinkedStorageGroupsSavedData reloaded = codec.parse(ops, persisted).getOrThrow();
			return (TankLinkedStorageHostWrapper) reloaded.manager().resolveVirtualHost(primary, true).orElseThrow();
		}

		private LinkedStorageEndpointData createGroup(FluidStack fluid) {
			UUID endpointId = UUID.randomUUID();
			ContainerContents initial = new ContainerContents();
			initial.tank().setFluid(fluid);
			UUID group = authority.manager().createGroup(UUID.randomUUID(), endpointId, new LinkedStorageHostDescriptor(TankLinkedStorageHostWrapper.FACTORY_ID,
					TankLinkedStorageHostWrapper.carrier(TankTier.IRON, 1, Component.literal("Shared"), false)), initial);
			return new LinkedStorageEndpointData(group, endpointId);
		}

		private LinkedStorageEndpointData secondary() {
			return authority.manager().createSecondaryEndpoint(primary).orElseThrow();
		}

		private UpgradeEndpoints install(Item upgrade) {
			host.getUpgradeHandler().setStackInSlot(0, new ItemStack(upgrade));
			TankBlockEntity first = boundTank(BlockPos.ZERO, primary);
			TankBlockEntity peer = boundTank(BlockPos.ZERO.above(), secondary());
			peer.toggleLock();
			assertTrue(peer.isLocked());
			return new UpgradeEndpoints(first, peer);
		}

		@Override
		public void close() {
			factories.close();
		}
	}

	private static int insert(IStorageFluidHandler handler, FluidResource resource, int amount) {
		try (Transaction tx = Transaction.openRoot()) {
			int result = handler.insert(0, resource, amount, tx, true);
			tx.commit();
			return result;
		}
	}

	private static int extract(IStorageFluidHandler handler, int amount) {
		try (Transaction tx = Transaction.openRoot()) {
			int result = handler.extract(0, FluidResource.of(Fluids.WATER), amount, tx, true);
			tx.commit();
			return result;
		}
	}

	private static void populate(TankItemStorageWrapper wrapper, ContentsKind kind) {
		switch (kind) {
			case FLUID -> insert(wrapper.getTankFluidHandler(), FluidResource.of(Fluids.WATER), 1234);
			case UPGRADE -> {
				wrapper.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.PUMP_UPGRADE.get()));
				assertTrue(wrapper.getWrappedStorageStack().has(ModDataComponents.TANK_UPGRADES));
			}
			case CONTAINER -> wrapper.getContainerInventory().set(0, ItemResource.of(new ItemStack(Items.BUCKET)), 1);
		}
	}

	private static HostFixture sharedHost() {
		ILinkedStorageContents contents = mock(ILinkedStorageContents.class);
		UUID id = UUID.randomUUID();
		when(contents.contents()).thenReturn(new ContainerContents());
		when(contents.groupId()).thenReturn(id);
		TankLinkedStorageHostWrapper host = TankLinkedStorageHostWrapper.create(contents,
				TankLinkedStorageHostWrapper.carrier(TankTier.IRON, 3, Component.literal("Shared"), false));
		host.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
		insert(host.getTankFluidHandler(), FluidResource.of(Fluids.WATER), 50000);
		return new HostFixture(contents, id, host);
	}

	private enum ContentsKind {
		FLUID, UPGRADE, CONTAINER
	}

	private record HostFixture(ILinkedStorageContents contents, UUID id, TankLinkedStorageHostWrapper host) {
	}
}
