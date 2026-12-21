package net.p3pp3rf1y.sophisticatedstorage.item;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.p3pp3rf1y.sophisticatedcore.api.IStashStorageItem.StashResult;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.inventory.ContainerContents;
import net.p3pp3rf1y.sophisticatedcore.inventory.StorageWrapperRepository;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ClientLinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageHostDescriptor;
import net.p3pp3rf1y.sophisticatedcore.network.ItemStackReference;
import net.p3pp3rf1y.sophisticatedcore.settings.memory.MemorySettingsCategory;
import net.p3pp3rf1y.sophisticatedcore.settings.memory.MemorySettingsCategoryData;
import net.p3pp3rf1y.sophisticatedcore.util.NoopStorageWrapper;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.SophisticatedStorage;
import net.p3pp3rf1y.sophisticatedstorage.block.ItemContentsStorage;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageLinkedStorageHostWrapper;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageWrapper;
import net.p3pp3rf1y.sophisticatedstorage.client.render.ClientStorageContentsTooltip;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.network.RequestStorageContentsPayload;
import net.p3pp3rf1y.sophisticatedstorage.network.StorageContentsPayload;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StorageItemPreviewTest {
	@Nullable
	private static ConfigTracker configs;

	@BeforeAll
	static void initializeStorage() {
		if (!Config.SERVER_SPEC.isLoaded()) {
			configs = new ConfigTracker();
			configs.registerConfig(ModConfig.Type.SYNCED, Config.SERVER_SPEC, ModList.get().getModContainerById(SophisticatedStorage.MOD_ID).orElseThrow());
			configs.loadDefaultSyncedConfigs();
		}
		for (Item item : List.of(ModBlocks.SHULKER_BOX_ITEM.get(), ModBlocks.BARREL_ITEM.get(), Items.STONE)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
			}
		}
	}

	@AfterAll
	static void unloadConfig() {
		if (configs != null) {
			configs.unloadConfigs(ModConfig.Type.SYNCED);
		}
	}

	@ParameterizedTest
	@EnumSource(GroupPollingBoundary.class)
	void getHeightUsesPerGroupEligibilityWithoutResettingTheSharedTimestamp(GroupPollingBoundary boundary) {
		try (LinkedTooltipFixture fixture = new LinkedTooltipFixture()) {
			fixture.atTime(0);
			fixture.firstTooltip.getHeight(fixture.font);
			fixture.atTime(10);
			fixture.secondTooltip.getHeight(fixture.font);
			fixture.atTime(boundary.tick);

			fixture.firstTooltip.getHeight(fixture.font);

			assertEquals(Collections.nCopies(boundary.requestCount, fixture.firstGroup), fixture.firstTooltip.requests);
			assertEquals(List.of(fixture.secondGroup), fixture.secondTooltip.requests);
			assertEquals(boundary.lastRequestTime, fixture.firstTooltip.requestTime());
		}
	}

	@Test
	void getPreviewRebuildsAfterAConfigReloadWithoutAContentsChange() {
		try (Fixture fixture = new Fixture()) {
			fixture.data.setContents(fixture.uuid, contents(63));
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), fixture.uuid);
			IStorageWrapper first = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);

			Config.SERVER.onConfigReload(mock(ModConfigEvent.Reloading.class));
			IStorageWrapper changed = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);

			assertNotSame(first, changed);
			assertEquals(63, changed.getInventoryHandler().getStackInSlot(0).getCount());
		}
	}

	@ParameterizedTest
	@MethodSource("invalidLayoutNumbers")
	void createPreviewRejectsWrongTypeOrLossyPersistedLayoutNumbers(LayoutNumberParams params) {
		try (Fixture fixture = new Fixture()) {
			ContainerContents source = spy(contents(63));
			fixture.data.setContents(fixture.uuid, source);
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), fixture.uuid);
			CompoundTag metadata = new CompoundTag();
			switch (params.type()) {
				case STRING -> metadata.putString(params.key(), "27");
				case OVERSIZED_LONG -> metadata.putLong(params.key(), 1L << 40);
				case FRACTIONAL_DOUBLE -> metadata.putDouble(params.key(), 27.5D);
			}
			CompoundTag additional = new CompoundTag();
			additional.put(StorageBlockEntity.STORAGE_WRAPPER, metadata);
			fixture.data.setAdditionalBeData(fixture.uuid, additional);

			IStorageWrapper preview = StackStorageWrapper.createPreview(RegistryAccess.EMPTY, storage);

			assertSame(NoopStorageWrapper.INSTANCE, preview);
			verify(source, never()).copy();
			assertEquals(63, source.inventory().stacks().getFirst().getCount());
		}
	}

	@ParameterizedTest
	@EnumSource(InvalidPartition.class)
	void getItemStashableRejectsInconsistentLinkedPartitionsBeforeHandlerInitialization(InvalidPartition partition) {
		try (Fixture fixture = new Fixture()) {
			UUID group = UUID.randomUUID();
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), null);
			storage.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(group, UUID.randomUUID()));
			CompoundTag carrier = new CompoundTag();
			carrier.putString("storageType", "shulker_box");
			carrier.putInt("inventorySlots", 4);
			carrier.putInt("upgradeSlots", 0);
			carrier.putInt("baseStackSizeMultiplier", 1);
			CompoundTag descriptor = new CompoundTag();
			descriptor.putString(LinkedStorageHostDescriptor.FACTORY_ID_TAG, StorageLinkedStorageHostWrapper.FACTORY_ID.toString());
			descriptor.put(LinkedStorageHostDescriptor.VIRTUAL_CARRIER_TAG, carrier);
			ClientLinkedStorageContents.updateHostDescriptor(group, descriptor);
			ContainerContents source = contents(63);
			source.partitioner().reloadFrom(partition.data());
			ClientLinkedStorageContents.updateContents(group, 1, source, Component.literal("Linked"), 4, 0, 0);

			StashResult result = ((ShulkerBoxItem) storage.getItem()).getItemStashable(RegistryAccess.EMPTY, storage, stone(1));

			assertEquals(StashResult.NO_SPACE, result);
		}
	}

	@ParameterizedTest
	@EnumSource(StorageCarrier.class)
	void getPreviewReusesDetachedStorageWithoutChangingItsSource(StorageCarrier carrier) {
		try (Fixture fixture = new Fixture()) {
			ContainerContents contents = spy(contents(63));
			fixture.data.setContents(fixture.uuid, contents);
			ItemStack storage = stack(carrier.item(), fixture.uuid);
			ItemStack before = storage.copy();
			long repositoryRevision = StorageWrapperRepository.getWrapperCacheChangeCounter();

			IStorageWrapper first = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);
			IStorageWrapper repeated = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage.copy());
			try (Transaction transaction = Transaction.openRoot()) {
				assertEquals(carrier.acceptedItems, first.getInventoryForUpgradeProcessing().insert(ItemResource.of(stone(1)), 1, transaction));
			}

			assertSame(first, repeated);
			assertEquals(63, StorageItemClient.getPreview(RegistryAccess.EMPTY, storage).getInventoryHandler().getStackInSlot(0).getCount());
			assertEquals(63, contents.inventory().stacks().getFirst().getCount());
			assertEquals(before.getComponentsPatch(), storage.getComponentsPatch());
			assertEquals(repositoryRevision, StorageWrapperRepository.getWrapperCacheChangeCounter());
			assertTrue(fixture.data.findAdditionalBeData(fixture.uuid).isEmpty());
			verify(contents, times(1)).copy();
		}
	}

	@ParameterizedTest
	@EnumSource(StorageCarrier.class)
	void createPreviewIsolatesDeliberateLocalChangesFromSavedContents(StorageCarrier carrier) {
		try (Fixture fixture = new Fixture()) {
			ContainerContents source = contents(63);
			fixture.data.setContents(fixture.uuid, source);
			ItemStack storage = stack(carrier.item(), fixture.uuid);
			ItemStack before = storage.copy();

			IStorageWrapper preview = StackStorageWrapper.createPreview(RegistryAccess.EMPTY, storage);
			preview.getInventoryHandler().setStackInSlot(0, stone(64));

			assertEquals(64, preview.getInventoryHandler().getStackInSlot(0).getCount());
			assertEquals(63, source.inventory().stacks().getFirst().getCount());
			assertEquals(before.getComponentsPatch(), storage.getComponentsPatch());
		}
	}

	@Test
	void getHeightRequestsTheOrdinaryStorageContentsOnFirstUse() {
		try (OrdinaryTooltipFixture fixture = new OrdinaryTooltipFixture()) {
			fixture.atTime(100);

			fixture.tooltip.getHeight(fixture.font);

			assertEquals(List.of(fixture.expectedRequest()), fixture.outbound);
			assertEquals(100, fixture.tooltip.requestTime());
		}
	}

	@ParameterizedTest
	@EnumSource(PollingBoundary.class)
	void getHeightRespectsTheOrdinaryStoragePollingInterval(PollingBoundary boundary) {
		try (OrdinaryTooltipFixture fixture = new OrdinaryTooltipFixture()) {
			fixture.atTime(100);
			fixture.tooltip.getHeight(fixture.font);
			fixture.atTime(boundary.tick);

			fixture.tooltip.getHeight(fixture.font);

			assertEquals(Collections.nCopies(boundary.requestCount, fixture.expectedRequest()), fixture.outbound);
			assertEquals(boundary.lastRequestTime, fixture.tooltip.requestTime());
		}
	}

	@ParameterizedTest
	@EnumSource(PollingBoundary.class)
	void getItemStashableDoesNotSendRequestsOrChangeThePollingTime(PollingBoundary boundary) {
		try (OrdinaryTooltipFixture fixture = new OrdinaryTooltipFixture()) {
			fixture.atTime(100);
			fixture.tooltip.getHeight(fixture.font);
			fixture.atTime(boundary.tick);

			StashResult result = ((ShulkerBoxItem) fixture.storage.getItem()).getItemStashable(RegistryAccess.EMPTY, fixture.storage, stone(1));

			assertEquals(StashResult.MATCH_AND_SPACE, result);
			assertEquals(List.of(fixture.expectedRequest()), fixture.outbound);
			assertEquals(100, fixture.tooltip.requestTime());
		}
	}

	@Test
	void getPreviewReusesTheSnapshotForIdenticalReplies() {
		try (Fixture fixture = new Fixture()) {
			fixture.data.setContents(fixture.uuid, contents(63));
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), fixture.uuid);
			IStorageWrapper first = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);

			fixture.data.setContents(fixture.uuid, contents(63));

			assertSame(first, StorageItemClient.getPreview(RegistryAccess.EMPTY, storage));
		}
	}

	@Test
	void getPreviewReusesTheSnapshotWhenAnotherStorageChanges() {
		try (Fixture fixture = new Fixture()) {
			fixture.data.setContents(fixture.uuid, contents(63));
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), fixture.uuid);
			IStorageWrapper first = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);

			fixture.data.setContents(UUID.randomUUID(), new ContainerContents());

			assertSame(first, StorageItemClient.getPreview(RegistryAccess.EMPTY, storage));
		}
	}

	@Test
	void getPreviewRefreshesAfterItsContentsChange() {
		try (Fixture fixture = new Fixture()) {
			fixture.data.setContents(fixture.uuid, contents(63));
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), fixture.uuid);
			IStorageWrapper first = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);

			fixture.data.setContents(fixture.uuid, contents(62));
			IStorageWrapper updated = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);

			assertNotSame(first, updated);
			assertEquals(62, updated.getInventoryHandler().getStackInSlot(0).getCount());
		}
	}

	@Test
	void getPreviewRefreshesAfterItsMemorySettingsChange() {
		try (Fixture fixture = new Fixture()) {
			ContainerContents source = contents(63);
			fixture.data.setContents(fixture.uuid, source);
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), fixture.uuid);
			IStorageWrapper first = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);
			ContainerContents settingsChanged = source.copy();
			MemorySettingsCategoryData memory = new MemorySettingsCategoryData();
			memory.slotFilterItems().put(0, Items.STONE);
			settingsChanged.settings().categories().put(MemorySettingsCategory.NAME, memory);

			fixture.data.setContents(fixture.uuid, settingsChanged);
			IStorageWrapper withSettings = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);

			assertNotSame(first, withSettings);
			assertTrue(withSettings.getSettingsHandler().getTypeCategory(MemorySettingsCategory.class).matchesFilter(stone(1)));
		}
	}

	@Test
	void getPreviewRefreshesAfterTheItemComponentsChange() {
		try (Fixture fixture = new Fixture()) {
			fixture.data.setContents(fixture.uuid, contents(63));
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), fixture.uuid);
			IStorageWrapper first = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);

			storage.set(DataComponents.CUSTOM_NAME, Component.literal("Changed storage"));
			IStorageWrapper updated = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);

			assertNotSame(first, updated);
		}
	}

	@ParameterizedTest
	@EnumSource(StorageIdentity.class)
	void getPreviewDoesNotCreateMissingContentsOrIdentity(StorageIdentity identity) {
		try (Fixture fixture = new Fixture()) {
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), identity == StorageIdentity.UNKNOWN_UUID ? fixture.uuid : null);
			ItemStack before = storage.copy();
			long revision = fixture.data.getContentsRevision(fixture.uuid);

			IStorageWrapper preview = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);
			preview.getInventoryHandler();

			assertEquals(before.getComponentsPatch(), storage.getComponentsPatch());
			assertTrue(fixture.data.findContents(fixture.uuid).isEmpty());
			assertTrue(fixture.data.findAdditionalBeData(fixture.uuid).isEmpty());
			assertEquals(revision, fixture.data.getContentsRevision(fixture.uuid));
		}
	}

	@Test
	void handlePayloadRefreshesStackCachedLiveWrappersAndSettingsWithoutChangingOldPreviews() {
		try (Fixture fixture = new Fixture()) {
			fixture.data.setContents(fixture.uuid, contents(63));
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), fixture.uuid);
			StackStorageWrapper live = StackStorageWrapper.fromStack(RegistryAccess.EMPTY, storage);
			IStorageWrapper preview = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);
			assertEquals(63, live.getInventoryHandler().getStackInSlot(0).getCount());
			ContainerContents changed = contents(62);
			MemorySettingsCategoryData memory = new MemorySettingsCategoryData();
			memory.slotFilterItems().put(0, Items.STONE);
			changed.settings().categories().put(MemorySettingsCategory.NAME, memory);

			StorageContentsPayload.handlePayload(new StorageContentsPayload(fixture.uuid, changed), mock(IPayloadContext.class));

			assertEquals(62, live.getInventoryHandler().getStackInSlot(0).getCount());
			assertTrue(live.getSettingsHandler().getTypeCategory(MemorySettingsCategory.class).matchesFilter(stone(1)));
			assertEquals(63, preview.getInventoryHandler().getStackInSlot(0).getCount());
			assertNotSame(preview, StorageItemClient.getPreview(RegistryAccess.EMPTY, storage));
		}
	}

	@Test
	void getPreviewUsesTheCanonicalLinkedHostCapacity() {
		try (Fixture fixture = new Fixture()) {
			UUID group = UUID.randomUUID();
			installLinkedShulkerContents(group);
			ItemStack storage = linkedStorage(group);

			IStorageWrapper preview = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);

			assertEquals(4, preview.getInventoryHandler().size());
			assertEquals(1, preview.getBaseStackSizeMultiplier());
		}
	}

	@ParameterizedTest
	@EnumSource(LinkedCandidate.class)
	void getItemStashableUsesTheCanonicalLinkedHostPolicy(LinkedCandidate candidate) {
		try (Fixture fixture = new Fixture()) {
			UUID group = UUID.randomUUID();
			installLinkedShulkerContents(group);
			ItemStack storage = linkedStorage(group);
			ItemStack before = storage.copy();

			StashResult result = ((ShulkerBoxItem) storage.getItem()).getItemStashable(RegistryAccess.EMPTY, storage, candidate.stack());

			assertEquals(candidate.expected, result);
			assertEquals(63, ClientLinkedStorageContents.getContents(group).orElseThrow().contents().inventory().stacks().getFirst().getCount());
			assertEquals(before.getComponentsPatch(), storage.getComponentsPatch());
		}
	}

	@Test
	void getItemStashableRejectsLinkedStorageWithoutContents() {
		try (Fixture fixture = new Fixture()) {
			UUID group = UUID.randomUUID();
			ItemStack storage = linkedStorage(group);

			StashResult result = ((ShulkerBoxItem) storage.getItem()).getItemStashable(RegistryAccess.EMPTY, storage, stone(1));

			assertEquals(StashResult.NO_SPACE, result);
		}
	}

	@Test
	void getItemStashableRejectsLinkedStorageWithoutAHostDescriptor() {
		try (Fixture fixture = new Fixture()) {
			UUID group = UUID.randomUUID();
			ItemStack storage = linkedStorage(group);
			ClientLinkedStorageContents.updateContents(group, 1, contents(63), Component.literal("Linked"), 4, 0, 0);

			StashResult result = ((ShulkerBoxItem) storage.getItem()).getItemStashable(RegistryAccess.EMPTY, storage, stone(1));

			assertEquals(StashResult.NO_SPACE, result);
		}
	}

	@ParameterizedTest
	@MethodSource("invalidLinkedLayouts")
	void createPreviewRejectsInvalidLinkedLayouts(InvalidStorageLayout layout) {
		try (Fixture fixture = new Fixture()) {
			ItemStack storage = invalidLinkedStorage(layout);
			ItemStack before = storage.copy();

			IStorageWrapper preview = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);

			assertSame(NoopStorageWrapper.INSTANCE, preview);
			assertEquals(before.getComponentsPatch(), storage.getComponentsPatch());
		}
	}

	@ParameterizedTest
	@MethodSource("invalidLinkedLayouts")
	void getItemStashableRejectsInvalidLinkedLayouts(InvalidStorageLayout layout) {
		try (Fixture fixture = new Fixture()) {
			ItemStack storage = invalidLinkedStorage(layout);
			ItemStack before = storage.copy();

			StashResult result = ((ShulkerBoxItem) storage.getItem()).getItemStashable(RegistryAccess.EMPTY, storage, stone(1));

			assertEquals(StashResult.NO_SPACE, result);
			assertEquals(before.getComponentsPatch(), storage.getComponentsPatch());
			UUID group = storage.get(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT).groupId();
			assertEquals(63, ClientLinkedStorageContents.getContents(group).orElseThrow().contents().inventory().stacks().getFirst().getCount());
		}
	}

	private static Stream<InvalidStorageLayout> invalidLinkedLayouts() {
		return Stream.of(new InvalidStorageLayout("missing type", "", 4, 0, 1, 0), new InvalidStorageLayout("negative inventory", "shulker_box", -1, 0, 1, 0),
				new InvalidStorageLayout("zero multiplier", "shulker_box", 4, 0, 0, 0),
				new InvalidStorageLayout("unknown type", "unsupported_storage", 4, 0, 1, 0),
				new InvalidStorageLayout("negative columns", "shulker_box", 4, 0, 1, -1),
				new InvalidStorageLayout("oversized inventory", "shulker_box", Config.Server.StorageConfig.MAX_INVENTORY_SLOTS + 1, 0, 1, 0),
				new InvalidStorageLayout("integer-max inventory", "shulker_box", Integer.MAX_VALUE, 0, 1, 0),
				new InvalidStorageLayout("oversized double chest", "chest", Config.Server.StorageConfig.MAX_INVENTORY_SLOTS * 2 + 1, 0, 1, 0),
				new InvalidStorageLayout("oversized limited barrel", "limited_barrel", 5, 0, 1, 0),
				new InvalidStorageLayout("oversized upgrades", "shulker_box", 4, Config.Server.StorageConfig.MAX_UPGRADE_SLOTS + 1, 1, 0),
				new InvalidStorageLayout("oversized double-chest upgrades", "chest", 4, Config.Server.StorageConfig.MAX_UPGRADE_SLOTS * 2 + 1, 1, 0),
				new InvalidStorageLayout("oversized multiplier", "limited_barrel", 4, 0, Config.Server.LimitedBarrelConfig.MAX_BASE_SLOT_LIMIT_MULTIPLIER + 1,
						0),
				new InvalidStorageLayout("ordinary multiplier", "shulker_box", 4, 0, 2, 0), new InvalidStorageLayout("chest multiplier", "chest", 4, 0, 2, 0),
				new InvalidStorageLayout("overflowing columns", "shulker_box", 4, 0, 1, Integer.MAX_VALUE));
	}

	private static ItemStack invalidLinkedStorage(InvalidStorageLayout layout) {
		UUID group = UUID.randomUUID();
		ClientLinkedStorageContents.updateContents(group, 1, contents(63), Component.literal("Linked"), 4, 0, layout.columnsTaken());
		CompoundTag carrier = new CompoundTag();
		if (!layout.storageType().isEmpty()) {
			carrier.putString("storageType", layout.storageType());
		}
		carrier.putInt("inventorySlots", layout.inventorySlots());
		carrier.putInt("upgradeSlots", layout.upgradeSlots());
		carrier.putInt("baseStackSizeMultiplier", layout.multiplier());
		CompoundTag descriptor = new CompoundTag();
		descriptor.putString(LinkedStorageHostDescriptor.FACTORY_ID_TAG, StorageLinkedStorageHostWrapper.FACTORY_ID.toString());
		descriptor.put(LinkedStorageHostDescriptor.VIRTUAL_CARRIER_TAG, carrier);
		ClientLinkedStorageContents.updateHostDescriptor(group, descriptor);
		return linkedStorage(group);
	}

	private static ItemStack linkedStorage(UUID group) {
		ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), null);
		storage.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(group, UUID.randomUUID()));
		return storage;
	}

	private record InvalidStorageLayout(String name, String storageType, int inventorySlots, int upgradeSlots, int multiplier, int columnsTaken) {
		@Override
		public String toString() {
			return name;
		}
	}

	private enum InvalidNumberType {
		STRING, OVERSIZED_LONG, FRACTIONAL_DOUBLE
	}

	private static Stream<LayoutNumberParams> invalidLayoutNumbers() {
		return Stream.of(StorageWrapper.NUMBER_OF_INVENTORY_SLOTS, StorageWrapper.NUMBER_OF_UPGRADE_SLOTS, "columnsTaken")
				.flatMap(key -> Stream.of(InvalidNumberType.values()).map(type -> new LayoutNumberParams(key, type)));
	}

	private record LayoutNumberParams(String key, InvalidNumberType type) {
		@Override
		public String toString() {
			return key + " / " + type;
		}
	}

	private enum InvalidPartition {
		MISMATCHED_NAMES, OUTSIDE_INVENTORY, DUPLICATE_START;

		ContainerContents.PartitionerData data() {
			return switch (this) {
				case MISMATCHED_NAMES -> new ContainerContents.PartitionerData(new int[]{0}, List.of("default", "default"));
				case OUTSIDE_INVENTORY -> new ContainerContents.PartitionerData(new int[]{0, 4}, List.of("default", "default"));
				case DUPLICATE_START -> new ContainerContents.PartitionerData(new int[]{0, 0}, List.of("default", "default"));
			};
		}
	}

	private enum StorageCarrier {
		SHULKER(1), PACKED_BARREL(0);

		private final int acceptedItems;

		StorageCarrier(int acceptedItems) {
			this.acceptedItems = acceptedItems;
		}

		Item item() {
			return this == SHULKER ? ModBlocks.SHULKER_BOX_ITEM.get() : ModBlocks.BARREL_ITEM.get();
		}
	}

	private enum StorageIdentity {
		UNKNOWN_UUID, MISSING_UUID
	}

	@Test
	void getPreviewRejectsBackingUpgradesBeyondTheDeclaredCapacity() {
		try (Fixture fixture = new Fixture()) {
			UUID group = UUID.randomUUID();
			ContainerContents source = contents(63);
			source.upgrades().stacks().add(ItemStack.EMPTY);
			source.upgrades().stacks().add(ItemStack.EMPTY);
			ClientLinkedStorageContents.updateContents(group, 1, source, Component.literal("Linked"), 4, 1, 0);
			CompoundTag carrier = new CompoundTag();
			carrier.putString("storageType", "shulker_box");
			carrier.putInt("inventorySlots", 4);
			carrier.putInt("upgradeSlots", 1);
			carrier.putInt("baseStackSizeMultiplier", 1);
			CompoundTag descriptor = new CompoundTag();
			descriptor.putString(LinkedStorageHostDescriptor.FACTORY_ID_TAG, StorageLinkedStorageHostWrapper.FACTORY_ID.toString());
			descriptor.put(LinkedStorageHostDescriptor.VIRTUAL_CARRIER_TAG, carrier);
			ClientLinkedStorageContents.updateHostDescriptor(group, descriptor);
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), null);
			storage.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(group, UUID.randomUUID()));

			StashResult result = ((ShulkerBoxItem) storage.getItem()).getItemStashable(RegistryAccess.EMPTY, storage, stone(1));

			assertEquals(StashResult.NO_SPACE, result);
			assertEquals(2, source.upgrades().stacks().size());
			assertEquals(63, source.inventory().stacks().getFirst().getCount());
		}
	}

	@ParameterizedTest
	@EnumSource(StorageCarrier.class)
	void createPreviewRejectsOrdinaryBackingUpgradesBeforeCopyingContents(StorageCarrier carrier) {
		try (Fixture fixture = new Fixture()) {
			ContainerContents source = spy(contents(63));
			source.upgrades().stacks().add(ItemStack.EMPTY);
			source.upgrades().stacks().add(ItemStack.EMPTY);
			fixture.data.removeContents(fixture.uuid);
			fixture.data.setContents(fixture.uuid, source);
			ItemStack storage = stack(carrier.item(), fixture.uuid);
			storage.set(ModCoreDataComponents.NUMBER_OF_UPGRADE_SLOTS, 1);
			ItemStack before = storage.copy();
			long revision = fixture.data.getContentsRevision(fixture.uuid);

			IStorageWrapper preview = StackStorageWrapper.createPreview(RegistryAccess.EMPTY, storage);

			assertSame(NoopStorageWrapper.INSTANCE, preview);
			verify(source, never()).copy();
			assertSame(source, fixture.data.findContents(fixture.uuid).orElseThrow());
			assertEquals(revision, fixture.data.getContentsRevision(fixture.uuid));
			assertEquals(before.getComponentsPatch(), storage.getComponentsPatch());
			assertEquals(2, source.upgrades().stacks().size());
			assertEquals(63, source.inventory().stacks().getFirst().getCount());
		}
	}

	@Test
	void getItemStashableRejectsOrdinaryBackingUpgradesBeyondTheDeclaredCapacity() {
		try (Fixture fixture = new Fixture()) {
			ContainerContents source = contents(63);
			source.upgrades().stacks().add(ItemStack.EMPTY);
			source.upgrades().stacks().add(ItemStack.EMPTY);
			fixture.data.setContents(fixture.uuid, source);
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), fixture.uuid);
			storage.set(ModCoreDataComponents.NUMBER_OF_UPGRADE_SLOTS, 1);
			ItemStack before = storage.copy();

			StashResult result = ((ShulkerBoxItem) storage.getItem()).getItemStashable(RegistryAccess.EMPTY, storage, stone(1));

			assertEquals(StashResult.NO_SPACE, result);
			assertEquals(before.getComponentsPatch(), storage.getComponentsPatch());
			assertEquals(2, source.upgrades().stacks().size());
		}
	}

	@ParameterizedTest
	@MethodSource("invalidStorageMetadata")
	void createPreviewRejectsOrdinaryMetadataBeforeDeserializationOrCopyingContents(InvalidStorageMetadata layout) {
		try (Fixture fixture = new Fixture()) {
			ContainerContents source = spy(contents(63));
			fixture.data.setContents(fixture.uuid, source);
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), fixture.uuid);
			ItemStack before = storage.copy();
			CompoundTag metadata = new CompoundTag();
			metadata.putInt(StorageWrapper.NUMBER_OF_INVENTORY_SLOTS, layout.inventorySlots());
			metadata.putInt(StorageWrapper.NUMBER_OF_UPGRADE_SLOTS, layout.upgradeSlots());
			metadata.putInt("columnsTaken", layout.columnsTaken());
			CompoundTag additional = new CompoundTag();
			additional.put(StorageBlockEntity.STORAGE_WRAPPER, metadata);
			fixture.data.setAdditionalBeData(fixture.uuid, additional);
			CompoundTag additionalBefore = additional.copy();
			long revision = fixture.data.getContentsRevision(fixture.uuid);

			IStorageWrapper preview = StackStorageWrapper.createPreview(RegistryAccess.EMPTY, storage);

			assertSame(NoopStorageWrapper.INSTANCE, preview);
			verify(source, never()).copy();
			assertEquals(additionalBefore, additional, layout.name());
			assertEquals(revision, fixture.data.getContentsRevision(fixture.uuid), layout.name());
			assertEquals(before.getComponentsPatch(), storage.getComponentsPatch(), layout.name());
			assertEquals(63, source.inventory().stacks().getFirst().getCount(), layout.name());
		}
	}

	@ParameterizedTest
	@MethodSource("invalidStorageMetadata")
	void getItemStashableRejectsInvalidOrdinaryMetadata(InvalidStorageMetadata layout) {
		try (Fixture fixture = new Fixture()) {
			fixture.data.setContents(fixture.uuid, contents(63));
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), fixture.uuid);
			ItemStack before = storage.copy();
			CompoundTag metadata = new CompoundTag();
			metadata.putInt(StorageWrapper.NUMBER_OF_INVENTORY_SLOTS, layout.inventorySlots());
			metadata.putInt(StorageWrapper.NUMBER_OF_UPGRADE_SLOTS, layout.upgradeSlots());
			metadata.putInt("columnsTaken", layout.columnsTaken());
			CompoundTag additional = new CompoundTag();
			additional.put(StorageBlockEntity.STORAGE_WRAPPER, metadata);
			fixture.data.setAdditionalBeData(fixture.uuid, additional);

			StashResult result = ((ShulkerBoxItem) storage.getItem()).getItemStashable(RegistryAccess.EMPTY, storage, stone(1));

			assertEquals(StashResult.NO_SPACE, result);
			assertEquals(before.getComponentsPatch(), storage.getComponentsPatch());
		}
	}

	private static Stream<InvalidStorageMetadata> invalidStorageMetadata() {
		return Stream.of(new InvalidStorageMetadata("negative inventory", -1, 1, 0), new InvalidStorageMetadata("oversized inventory", Integer.MAX_VALUE, 1, 0),
				new InvalidStorageMetadata("negative upgrades", 27, -1, 0), new InvalidStorageMetadata("oversized upgrades", 27, Integer.MAX_VALUE, 0),
				new InvalidStorageMetadata("negative columns", 27, 1, -1), new InvalidStorageMetadata("oversized columns", 27, 1, Integer.MAX_VALUE));
	}

	private record InvalidStorageMetadata(String name, int inventorySlots, int upgradeSlots, int columnsTaken) {
		@Override
		public String toString() {
			return name;
		}
	}

	@ParameterizedTest
	@MethodSource("supportedMaximumLayouts")
	void getPreviewAcceptsSupportedMaximumLayoutsIncludingDoubleChestUpgrades(SupportedStorageLayout layout) {
		try (Fixture fixture = new Fixture()) {
			UUID group = UUID.randomUUID();
			ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), null);
			storage.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(group, UUID.randomUUID()));
			ClientLinkedStorageContents.updateContents(group, 1, contents(63), Component.literal("Linked"), layout.inventorySlots(), layout.upgradeSlots(), 0);
			CompoundTag carrier = new CompoundTag();
			carrier.putString("storageType", layout.storageType());
			carrier.putInt("inventorySlots", layout.inventorySlots());
			carrier.putInt("upgradeSlots", layout.upgradeSlots());
			carrier.putInt("baseStackSizeMultiplier", layout.multiplier());
			CompoundTag descriptor = new CompoundTag();
			descriptor.putString(LinkedStorageHostDescriptor.FACTORY_ID_TAG, StorageLinkedStorageHostWrapper.FACTORY_ID.toString());
			descriptor.put(LinkedStorageHostDescriptor.VIRTUAL_CARRIER_TAG, carrier);
			ClientLinkedStorageContents.updateHostDescriptor(group, descriptor);

			IStorageWrapper preview = StorageItemClient.getPreview(RegistryAccess.EMPTY, storage);

			assertEquals(layout.inventorySlots(), preview.getInventoryHandler().size(), layout.storageType());
			assertEquals(layout.upgradeSlots(), preview.getUpgradeHandler().size(), layout.storageType());
			assertEquals(layout.multiplier(), preview.getBaseStackSizeMultiplier(), layout.storageType());
		}
	}

	private static Stream<SupportedStorageLayout> supportedMaximumLayouts() {
		return Stream.of(
				new SupportedStorageLayout("shulker_box", Config.Server.StorageConfig.MAX_INVENTORY_SLOTS, Config.Server.StorageConfig.MAX_UPGRADE_SLOTS, 1),
				new SupportedStorageLayout("chest", Config.Server.StorageConfig.MAX_INVENTORY_SLOTS * 2, Config.Server.StorageConfig.MAX_UPGRADE_SLOTS * 2, 1),
				new SupportedStorageLayout("limited_barrel", 4, Config.Server.LimitedBarrelConfig.MAX_UPGRADE_SLOTS,
						Config.Server.LimitedBarrelConfig.MAX_BASE_SLOT_LIMIT_MULTIPLIER));
	}

	private record SupportedStorageLayout(String storageType, int inventorySlots, int upgradeSlots, int multiplier) {
		@Override
		public String toString() {
			return storageType;
		}
	}

	@Test
	void getHeightRequestsAnUnavailableLinkedHostOnFirstUse() {
		try (LinkedTooltipFixture fixture = new LinkedTooltipFixture()) {
			fixture.atTime(100);

			fixture.firstTooltip.getHeight(fixture.font);

			assertEquals(List.of(fixture.firstGroup), fixture.firstTooltip.requests);
			assertEquals(100, fixture.firstTooltip.requestTime());
		}
	}

	@Test
	void getHeightKeepsThePollingTimeWhenTheLinkedHostArrives() {
		try (LinkedTooltipFixture fixture = new LinkedTooltipFixture()) {
			fixture.atTime(100);
			fixture.firstTooltip.getHeight(fixture.font);
			installLinkedShulkerContents(fixture.firstGroup);
			fixture.atTime(110);

			fixture.firstTooltip.getHeight(fixture.font);

			assertEquals(List.of(fixture.firstGroup), fixture.firstTooltip.requests);
			assertEquals(100, fixture.firstTooltip.requestTime());
		}
	}

	@Test
	void getHeightKeepsThePollingTimeWhenTheLinkedHostDisappears() {
		try (LinkedTooltipFixture fixture = new LinkedTooltipFixture()) {
			installLinkedShulkerContents(fixture.firstGroup);
			fixture.atTime(121);
			fixture.firstTooltip.getHeight(fixture.font);
			ClientLinkedStorageContents.updateHostDescriptor(fixture.firstGroup, new CompoundTag());
			fixture.atTime(125);

			fixture.firstTooltip.getHeight(fixture.font);

			assertEquals(List.of(fixture.firstGroup), fixture.firstTooltip.requests);
			assertEquals(121, fixture.firstTooltip.requestTime());
		}
	}

	@Test
	void getHeightRequestsADisappearedLinkedHostAfterThePollingInterval() {
		try (LinkedTooltipFixture fixture = new LinkedTooltipFixture()) {
			installLinkedShulkerContents(fixture.firstGroup);
			fixture.atTime(121);
			fixture.firstTooltip.getHeight(fixture.font);
			ClientLinkedStorageContents.updateHostDescriptor(fixture.firstGroup, new CompoundTag());
			fixture.atTime(142);

			fixture.firstTooltip.getHeight(fixture.font);

			assertEquals(List.of(fixture.firstGroup, fixture.firstGroup), fixture.firstTooltip.requests);
			assertEquals(142, fixture.firstTooltip.requestTime());
		}
	}

	private static void installLinkedShulkerContents(UUID group) {
		ClientLinkedStorageContents.updateContents(group, 1, contents(63), Component.literal("Linked"), 4, 0, 0);
		CompoundTag carrier = new CompoundTag();
		carrier.putString("storageType", "shulker_box");
		carrier.putInt("inventorySlots", 4);
		carrier.putInt("baseStackSizeMultiplier", 1);
		CompoundTag descriptor = new CompoundTag();
		descriptor.putString(LinkedStorageHostDescriptor.FACTORY_ID_TAG, StorageLinkedStorageHostWrapper.FACTORY_ID.toString());
		descriptor.put(LinkedStorageHostDescriptor.VIRTUAL_CARRIER_TAG, carrier);
		ClientLinkedStorageContents.updateHostDescriptor(group, descriptor);
	}

	private static ItemStack stack(Item item, @Nullable UUID uuid) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.MAX_STACK_SIZE, 1);
		if (uuid != null) {
			stack.set(ModCoreDataComponents.STORAGE_UUID, uuid);
		}
		return stack;
	}

	private static ItemStack stone(int count) {
		ItemStack stack = new ItemStack(Items.STONE, count);
		stack.set(DataComponents.MAX_STACK_SIZE, 64);
		return stack;
	}

	private static ContainerContents contents(int count) {
		ContainerContents contents = new ContainerContents();
		contents.inventory().resize(1);
		contents.inventory().stacks().set(0, stone(count));
		return contents;
	}

	private enum PollingBoundary {
		AT_INTERVAL_LIMIT(120, 1, 100), AFTER_INTERVAL_LIMIT(121, 2, 121);

		private final long tick;
		private final int requestCount;
		private final long lastRequestTime;

		PollingBoundary(long tick, int requestCount, long lastRequestTime) {
			this.tick = tick;
			this.requestCount = requestCount;
			this.lastRequestTime = lastRequestTime;
		}
	}

	private enum GroupPollingBoundary {
		AT_INTERVAL_LIMIT(20, 1, 10), AFTER_INTERVAL_LIMIT(21, 2, 21);

		private final long tick;
		private final int requestCount;
		private final long lastRequestTime;

		GroupPollingBoundary(long tick, int requestCount, long lastRequestTime) {
			this.tick = tick;
			this.requestCount = requestCount;
			this.lastRequestTime = lastRequestTime;
		}
	}

	private enum LinkedCandidate {
		EXISTING_ITEM(StashResult.MATCH_AND_SPACE), NESTED_SHULKER(StashResult.NO_SPACE);

		private final StashResult expected;

		LinkedCandidate(StashResult expected) {
			this.expected = expected;
		}

		private ItemStack stack() {
			return this == EXISTING_ITEM ? stone(1) : StorageItemPreviewTest.stack(ModBlocks.SHULKER_BOX_ITEM.get(), null);
		}
	}

	private static class OrdinaryTooltipFixture implements AutoCloseable {
		private final Fixture context = new Fixture();
		private final MockedStatic<ItemStackReference> references = mockStatic(ItemStackReference.class);
		private final MockedStatic<ClientPacketDistributor> packets = mockStatic(ClientPacketDistributor.class);
		private final ItemStack storage = stack(ModBlocks.SHULKER_BOX_ITEM.get(), context.uuid);
		private final TestTooltip tooltip = new TestTooltip(storage);
		private final Font font = mock(Font.class);
		private final ItemStackReference reference = new ItemStackReference(ItemStackReference.PLAYER_INVENTORY, 0, "", "");
		private final List<CustomPacketPayload> outbound = new ArrayList<>();
		private final long previousRequestTime = tooltip.requestTime();

		private OrdinaryTooltipFixture() {
			context.data.setContents(context.uuid, contents(63));
			tooltip.forwardRequests = true;
			references.when(() -> ItemStackReference.find(eq(context.minecraft.player), any(ItemStack.class))).thenReturn(Optional.of(reference));
			packets.when(() -> ClientPacketDistributor.sendToServer(any(CustomPacketPayload.class))).thenAnswer(invocation -> {
				outbound.add(invocation.getArgument(0));
				return null;
			});
		}

		private void atTime(long tick) {
			when(context.minecraft.level.getGameTime()).thenReturn(tick);
		}

		private RequestStorageContentsPayload expectedRequest() {
			return new RequestStorageContentsPayload(context.uuid, reference);
		}

		@Override
		public void close() {
			try {
				tooltip.requestTime(previousRequestTime);
			} finally {
				try {
					packets.close();
				} finally {
					try {
						references.close();
					} finally {
						context.close();
					}
				}
			}
		}
	}

	private static class LinkedTooltipFixture implements AutoCloseable {
		private final Fixture context = new Fixture();
		private final UUID firstGroup = UUID.randomUUID();
		private final UUID secondGroup = UUID.randomUUID();
		private final TestTooltip firstTooltip = new TestTooltip(linkedStorage(firstGroup));
		private final TestTooltip secondTooltip = new TestTooltip(linkedStorage(secondGroup));
		private final Font font = mock(Font.class);
		private final long previousRequestTime = firstTooltip.requestTime();

		private void atTime(long tick) {
			when(context.minecraft.level.getGameTime()).thenReturn(tick);
		}

		@Override
		public void close() {
			try {
				firstTooltip.requestTime(previousRequestTime);
			} finally {
				context.close();
			}
		}
	}

	private static class Fixture implements AutoCloseable {
		private final MockedStatic<Minecraft> singleton = mockStatic(Minecraft.class);
		private final MockedStatic<FMLEnvironment> environment = mockStatic(FMLEnvironment.class);
		private final ItemContentsStorage data = ItemContentsStorage.get();
		private final UUID uuid = UUID.randomUUID();
		private final Minecraft minecraft = mock(Minecraft.class);

		private Fixture() {
			environment.when(FMLEnvironment::getDist).thenReturn(Dist.CLIENT);
			minecraft.level = mock(ClientLevel.class);
			minecraft.player = mock(LocalPlayer.class);
			when(minecraft.player.level()).thenReturn(minecraft.level);
			when(minecraft.level.registryAccess()).thenReturn(RegistryAccess.EMPTY);
			when(minecraft.isSameThread()).thenReturn(true);
			singleton.when(Minecraft::getInstance).thenReturn(minecraft);
		}

		@Override
		public void close() {
			try {
				ItemContentsStorage.clearClientContents();
				StorageItemClient.clearPreviews();
				ClientLinkedStorageContents.clear();
			} finally {
				try {
					environment.close();
				} finally {
					singleton.close();
				}
			}
		}
	}

	private static class TestTooltip extends ClientStorageContentsTooltip {
		private final List<UUID> requests = new ArrayList<>();
		private boolean forwardRequests;
		private TestTooltip(ItemStack storage) {
			super(new StorageContentsTooltip(storage));
		}

		private IStorageWrapper wrapper() {
			return getTooltipStorageWrapper();
		}

		@Override
		protected boolean shouldRefreshContents() {
			setShouldRefreshContents(false);
			return false;
		}

		@Override
		protected void sendInventorySyncRequest(UUID uuid) {
			if (forwardRequests) {
				super.sendInventorySyncRequest(uuid);
			}
			requests.add(uuid);
		}

		private long requestTime() {
			return getLastRequestTime();
		}

		private void requestTime(long time) {
			setLastRequestTime(time);
		}
	}
}
