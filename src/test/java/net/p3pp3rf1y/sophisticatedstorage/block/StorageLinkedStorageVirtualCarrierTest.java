package net.p3pp3rf1y.sophisticatedstorage.block;

import com.mojang.serialization.Lifecycle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.inventory.ContainerContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.renderdata.RenderData;
import net.p3pp3rf1y.sophisticatedcore.upgrades.FilterAttributes;
import net.p3pp3rf1y.sophisticatedcore.upgrades.PrimaryMatch;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class StorageLinkedStorageVirtualCarrierTest {
	private static RegistryAccess.Frozen registriesWithEnchantments;
	private static Holder<Enchantment> knockbackHolder;

	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageLinkedCapabilitiesTest.bootstrapMinecraft();
		Items.ENCHANTED_BOOK.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModItems.ADVANCED_HOPPER_UPGRADE.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModItems.PUMP_UPGRADE.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModBlocks.IRON_TANK_ITEM.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);

		MappedRegistry<Enchantment> enchantmentRegistry = new MappedRegistry<>(Registries.ENCHANTMENT, Lifecycle.stable());
		Enchantment knockback = Enchantment.enchantment(Enchantment.definition(HolderSet.empty(), 5, 2, Enchantment.dynamicCost(5, 20),
				Enchantment.dynamicCost(55, 20), 2, EquipmentSlotGroup.MAINHAND)).build(Enchantments.KNOCKBACK.identifier());
		knockbackHolder = enchantmentRegistry.register(Enchantments.KNOCKBACK, knockback, RegistrationInfo.BUILT_IN);
		enchantmentRegistry.freeze();

		List<Registry<?>> registries = new ArrayList<>();
		BuiltInRegistries.REGISTRY.forEach(registries::add);
		registries.add(enchantmentRegistry);
		registriesWithEnchantments = new RegistryAccess.ImmutableRegistryAccess(registries).freeze();
	}

	@AfterAll
	static void tearDown() {
		StorageLinkedCapabilitiesTest.clearConfig();
	}

	@Test
	void serializesExistingVirtualCarrierSchema() {
		StorageLinkedStorageVirtualCarrier carrier = new StorageLinkedStorageVirtualCarrier(BarrelBlockEntity.STORAGE_TYPE, "limited:12", "Shared Barrel", 12,
				2, 4, RenderData.EMPTY);

		CompoundTag tag = carrier.toTag();
		StorageLinkedStorageVirtualCarrier decoded = StorageLinkedStorageVirtualCarrier.fromTag(tag);

		assertEquals(BarrelBlockEntity.STORAGE_TYPE, tag.getStringOr("storageType", ""));
		assertEquals("limited:12", tag.getStringOr("compatibilityKey", ""));
		assertEquals("Shared Barrel", tag.getStringOr("displayName", ""));
		assertEquals(12, tag.getIntOr("inventorySlots", 0));
		assertEquals(2, tag.getIntOr("upgradeSlots", 0));
		assertEquals(4, tag.getIntOr("baseStackSizeMultiplier", 0));
		assertEquals(carrier, decoded);
	}

	@Test
	void decodesMissingFieldsWithExistingDefaults() {
		StorageLinkedStorageVirtualCarrier carrier = StorageLinkedStorageVirtualCarrier.fromTag(new CompoundTag());

		assertEquals("", carrier.storageType());
		assertEquals(StorageLinkedStorageHostWrapper.STANDARD_COMPATIBILITY_KEY, carrier.compatibilityKey());
		assertEquals("", carrier.displayName());
		assertEquals(0, carrier.inventorySlots());
		assertEquals(0, carrier.upgradeSlots());
		assertEquals(0, carrier.baseStackSizeMultiplier());
		assertEquals(RenderData.EMPTY, carrier.renderData());
	}

	@Test
	void roundTripsVirtualCarrierWithEnchantedUpgradeFilter() {
		ItemStack upgrade = createUpgradeWithEnchantedBookFilter(ModItems.ADVANCED_HOPPER_UPGRADE.get());
		StorageLinkedStorageVirtualCarrier carrier = new StorageLinkedStorageVirtualCarrier(ChestBlockEntity.STORAGE_TYPE,
				StorageLinkedStorageHostWrapper.STANDARD_COMPATIBILITY_KEY, "Linked Chest", 27, 2, 1, RenderData.EMPTY.withUpgradeItems(List.of(upgrade)));

		try (MockedStatic<RegistryHelper> registryMock = mockRegistryAccess()) {
			CompoundTag tag = carrier.toTag();
			StorageLinkedStorageVirtualCarrier decoded = StorageLinkedStorageVirtualCarrier.fromTag(tag);

			assertEquals(carrier, decoded);
			assertEnchantedBookFilterPreserved(decoded.renderData().getUpgradeItemStacks().get(0));
		}

		CompoundTag explicitTag = carrier.toTag(registriesWithEnchantments);
		assertEquals(StorageLinkedStorageHostWrapper.STANDARD_COMPATIBILITY_KEY,
				StorageLinkedStorageHostWrapper.getCompatibilityKey(explicitTag, registriesWithEnchantments));
		CompoundTag renamedTag = StorageLinkedStorageHostWrapper.withDisplayName(explicitTag, Component.literal("Renamed Chest"), registriesWithEnchantments);
		StorageLinkedStorageVirtualCarrier renamed = StorageLinkedStorageVirtualCarrier.fromTag(renamedTag, registriesWithEnchantments);
		assertEquals("Renamed Chest", renamed.displayName());
		assertEnchantedBookFilterPreserved(renamed.renderData().getUpgradeItemStacks().get(0));
	}

	@Test
	void linkedStorageHostSurvivesReinsertingUpgradeWithEnchantedFilterAndReopening() {
		ItemStack upgrade = createUpgradeWithEnchantedBookFilter(ModItems.ADVANCED_HOPPER_UPGRADE.get());
		ILinkedStorageContents contents = mock(ILinkedStorageContents.class);
		UUID groupId = UUID.randomUUID();
		ContainerContents containerContents = new ContainerContents();
		when(contents.groupId()).thenReturn(groupId);
		when(contents.contents()).thenReturn(containerContents);
		when(contents.getColumnsTaken()).thenReturn(0);

		AtomicReference<StorageLinkedStorageHostWrapper> hostRef = new AtomicReference<>();
		AtomicReference<CompoundTag> persistedCarrier = new AtomicReference<>();
		doAnswer(invocation -> {
			StorageLinkedStorageHostWrapper host = hostRef.get();
			if (host != null) {
				persistedCarrier.set(host.getVirtualCarrierSnapshot().orElseThrow());
			}
			return null;
		}).when(contents).markRenderDirty();

		try (MockedStatic<RegistryHelper> registryMock = mockRegistryAccess()) {
			CompoundTag initialCarrier = new StorageLinkedStorageVirtualCarrier(ChestBlockEntity.STORAGE_TYPE,
					StorageLinkedStorageHostWrapper.STANDARD_COMPATIBILITY_KEY, "Linked Chest", 27, 2, 1, RenderData.EMPTY).toTag();
			StorageLinkedStorageHostWrapper host = StorageLinkedStorageHostWrapper.create(contents, initialCarrier);
			hostRef.set(host);

			host.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.ADVANCED_HOPPER_UPGRADE.get()));
			host.getUpgradeHandler().setStackInSlot(0, ItemStack.EMPTY);
			host.getUpgradeHandler().setStackInSlot(0, upgrade.copy());

			CompoundTag snapshot = host.getVirtualCarrierSnapshot().orElseThrow();
			assertEquals(persistedCarrier.get(), snapshot);

			CompoundTag clientCarrier = StorageLinkedStorageHostWrapper.applyClientSnapshotProfile(snapshot, Component.literal("Linked Chest"), 27, 2);
			StorageLinkedStorageHostWrapper reopenedHost = StorageLinkedStorageHostWrapper.create(contents, clientCarrier);

			assertEnchantedBookFilterPreserved(reopenedHost.getRenderDataHandler().getUpgradeItems().get(0));
			assertEnchantedBookFilterPreserved(reopenedHost.getUpgradeHandler().getStackInSlot(0));
		}
	}

	@Test
	void tankLinkedCarrierAndHostPreserveEnchantedUpgradeRenderData() {
		ItemStack upgrade = createUpgradeWithEnchantedBookFilter(ModItems.PUMP_UPGRADE.get());
		ServerLevel level = mock(ServerLevel.class);
		when(level.registryAccess()).thenReturn(registriesWithEnchantments);

		TankBlockEntity tank = new TankBlockEntity(BlockPos.ZERO, ModBlocks.IRON_TANK.get().defaultBlockState());
		tank.setLevel(level);
		tank.getStorageWrapper().getRenderDataHandler().setUpgradeItems(List.of(upgrade));

		CompoundTag tankCarrier = tank.createTankCarrier();

		ILinkedStorageContents contents = mock(ILinkedStorageContents.class);
		when(contents.groupId()).thenReturn(UUID.randomUUID());
		when(contents.contents()).thenReturn(new ContainerContents());
		try (MockedStatic<RegistryHelper> registryMock = mockRegistryAccess()) {
			TankLinkedStorageHostWrapper host = TankLinkedStorageHostWrapper.create(contents, tankCarrier);
			assertEnchantedBookFilterPreserved(host.getRenderDataHandler().getUpgradeItems().get(0));

			host.getRenderDataHandler().setUpgradeItems(List.of(upgrade.copy()));
			CompoundTag updatedCarrier = host.getVirtualCarrierSnapshot().orElseThrow();
			TankLinkedStorageHostWrapper reloaded = TankLinkedStorageHostWrapper.create(contents, updatedCarrier);
			assertEnchantedBookFilterPreserved(reloaded.getRenderDataHandler().getUpgradeItems().get(0));
		}
	}

	private static MockedStatic<RegistryHelper> mockRegistryAccess() {
		MockedStatic<RegistryHelper> registryMock = mockStatic(RegistryHelper.class, CALLS_REAL_METHODS);
		registryMock.when(RegistryHelper::getRegistryAccess).thenReturn(Optional.of(registriesWithEnchantments));
		return registryMock;
	}

	private static ItemStack createUpgradeWithEnchantedBookFilter(net.minecraft.world.item.Item upgradeItem) {
		ItemStack enchantedBook = new ItemStack(Items.ENCHANTED_BOOK);
		ItemEnchantments.Mutable enchantments = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		enchantments.set(knockbackHolder, 2);
		enchantedBook.set(DataComponents.STORED_ENCHANTMENTS, enchantments.toImmutable());

		ItemStack upgrade = new ItemStack(upgradeItem);
		FilterAttributes filterAttributes = new FilterAttributes(Set.of(), true, false, true, PrimaryMatch.ITEM, false,
				ItemContainerContents.fromItems(List.of(enchantedBook)), false, false);
		upgrade.set(ModCoreDataComponents.INPUT_FILTER_ATTRIBUTES, filterAttributes);
		return upgrade;
	}

	private static void assertEnchantedBookFilterPreserved(ItemStack upgrade) {
		FilterAttributes filterAttributes = upgrade.get(ModCoreDataComponents.INPUT_FILTER_ATTRIBUTES);
		assertTrue(filterAttributes != null, "Expected INPUT_FILTER_ATTRIBUTES to be preserved");
		ItemStack filterBook = filterAttributes.filterItems().copyOne();
		assertTrue(filterBook.is(Items.ENCHANTED_BOOK), "Expected enchanted book in upgrade input filter");
		ItemEnchantments stored = filterBook.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
		assertEquals(2, stored.getLevel(knockbackHolder));
	}
}
