package net.p3pp3rf1y.sophisticatedstorage.item;

import com.electronwill.nightconfig.core.CommentedConfig;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.inventory.ITrackedContentsItemHandler;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.block.ItemContentsStorage;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.block.StorageWrapper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Constructor;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LinkedShulkerStashTest {
	@BeforeAll
	static void setup() throws ReflectiveOperationException {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		loadConfig(Config.SERVER_SPEC);
		loadConfig(Config.COMMON_SPEC);
	}

	@AfterAll
	static void unloadConfig() {
		Config.SERVER_SPEC.acceptConfig(null);
		Config.COMMON_SPEC.acceptConfig(null);
	}

	@Test
	void getItemStashablePreviewDoesNotCreateContentsIdentityForFreshShulker() {
		ItemStack shulker = new ItemStack(ModBlocks.SHULKER_BOX_ITEM.get());
		ItemStack original = shulker.copy();
		try (MockedStatic<ItemContentsStorage> contentsStorage = mockStatic(ItemContentsStorage.class)) {
			ShulkerBoxItem item = (ShulkerBoxItem) shulker.getItem();
			assertEquals(ShulkerBoxItem.StashResult.SPACE, item.getItemStashable(registries(), shulker, new ItemStack(Items.DIAMOND)));
			assertEquals(ShulkerBoxItem.StashResult.SPACE, item.getItemStashable(registries(), shulker, new ItemStack(Items.DIAMOND)));
			assertEquals(ShulkerBoxItem.StashResult.NO_SPACE, item.getItemStashable(registries(), shulker, new ItemStack(Items.SHULKER_BOX)));
			contentsStorage.verifyNoInteractions();
		}
		assertTrue(ItemStack.matches(original, shulker));
	}

	@Test
	void stashCreatesPersistentContentsForFreshShulker() {
		ItemStack shulker = new ItemStack(ModBlocks.SHULKER_BOX_ITEM.get());
		try (MockedStatic<RegistryHelper> registryHelper = mockStatic(RegistryHelper.class, CALLS_REAL_METHODS)) {
			registryHelper.when(RegistryHelper::getRegistryAccess).thenReturn(Optional.of(registries()));
			assertTrue(((ShulkerBoxItem) shulker.getItem()).stash(registries(), shulker, new ItemStack(Items.DIAMOND, 3), false).isEmpty());
			UUID uuid = shulker.get(ModCoreDataComponents.STORAGE_UUID);
			assertNotNull(uuid);
			try {
				ItemStackHandler inventory = new ItemStackHandler();
				inventory.deserializeNBT(registries(),
						ItemContentsStorage.get().getStorageContents(uuid).orElseThrow().getCompound(StorageBlockEntity.STORAGE_WRAPPER_TAG)
								.getCompound(StorageWrapper.CONTENTS_TAG).getCompound(InventoryHandler.INVENTORY_TAG));
				assertEquals(3, inventory.getStackInSlot(0).getCount());
				assertTrue(inventory.getStackInSlot(0).is(Items.DIAMOND));
			} finally {
				ItemContentsStorage.get().removeStorageContents(uuid);
			}
		}
	}

	private static RegistryAccess registries() {
		return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
	}

	private static void loadConfig(ModConfigSpec spec) throws ReflectiveOperationException {
		CommentedConfig config = CommentedConfig.inMemory();
		spec.correct(config);
		Constructor<?> constructor = Class.forName("net.neoforged.fml.config.LoadedConfig").getDeclaredConstructor(CommentedConfig.class, Path.class,
				ModConfig.class);
		constructor.setAccessible(true);
		spec.acceptConfig((IConfigSpec.ILoadedConfig) constructor.newInstance(config, null, null));
	}

	@Test
	void stashUsesCanonicalHandlerForSimulationAndExecutionWithoutCreatingStackStorage() {
		ItemStack shulker = endpoint();
		ItemStack incoming = new ItemStack(Items.DIAMOND, 7);
		IStorageWrapper host = mock(IStorageWrapper.class);
		ITrackedContentsItemHandler inventory = mock(ITrackedContentsItemHandler.class);
		when(host.getInventoryForUpgradeProcessing()).thenReturn(inventory);
		when(inventory.insertItem(incoming, true)).thenReturn(ItemStack.EMPTY);
		when(inventory.insertItem(incoming, false)).thenReturn(ItemStack.EMPTY);
		try (MockedStatic<StorageLinkedStorageResolver> resolver = mockStatic(StorageLinkedStorageResolver.class);
				MockedStatic<StackStorageWrapper> stackStorage = mockStatic(StackStorageWrapper.class)) {
			resolver.when(() -> StorageLinkedStorageResolver.resolveServerCanonicalHost(shulker)).thenReturn(Optional.of(host));

			assertTrue(((ShulkerBoxItem) shulker.getItem()).stash(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY), shulker, incoming, true)
					.isEmpty());
			assertTrue(((ShulkerBoxItem) shulker.getItem()).stash(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY), shulker, incoming, false)
					.isEmpty());

			verify(inventory).insertItem(incoming, true);
			verify(inventory).insertItem(incoming, false);
			assertFalse(shulker.has(ModCoreDataComponents.STORAGE_UUID));
			stackStorage.verifyNoInteractions();
		}
	}

	@Test
	void stashRejectsStaleEndpointWithoutFallingBackToOrdinaryContents() {
		ItemStack shulker = endpoint();
		ItemStack incoming = new ItemStack(Items.DIAMOND, 7);
		try (MockedStatic<StorageLinkedStorageResolver> resolver = mockStatic(StorageLinkedStorageResolver.class);
				MockedStatic<StackStorageWrapper> stackStorage = mockStatic(StackStorageWrapper.class)) {
			resolver.when(() -> StorageLinkedStorageResolver.resolveServerCanonicalHost(shulker)).thenReturn(Optional.empty());

			ItemStack remainder = ((ShulkerBoxItem) shulker.getItem()).stash(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY), shulker,
					incoming, false);

			assertEquals(7, remainder.getCount());
			assertFalse(shulker.has(ModCoreDataComponents.STORAGE_UUID));
			stackStorage.verifyNoInteractions();
		}
	}

	private static ItemStack endpoint() {
		ItemStack shulker = new ItemStack(ModBlocks.SHULKER_BOX_ITEM.get());
		shulker.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		return shulker;
	}
}
