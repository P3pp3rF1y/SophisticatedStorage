package net.p3pp3rf1y.sophisticatedstorage.item;

import com.electronwill.nightconfig.core.CommentedConfig;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.inventory.ITrackedContentsItemHandler;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageStackData;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.block.ItemContentsStorage;
import net.p3pp3rf1y.sophisticatedstorage.compat.recipeviewers.common.StorageRecipeViewerDisplaySpecTest;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LinkedShulkerStashTest {
	@BeforeAll
	static void setup() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		StorageRecipeViewerDisplaySpecTest.initializeStorageRegistriesForTests();
		CommentedConfig server = CommentedConfig.inMemory();
		Config.SERVER_SPEC.correct(server);
		Config.SERVER_SPEC.acceptConfig(server);
		CommentedConfig common = CommentedConfig.inMemory();
		Config.COMMON_SPEC.correct(common);
		Config.COMMON_SPEC.acceptConfig(common);
	}

	@AfterAll
	static void unloadConfig() {
		Config.SERVER_SPEC.acceptConfig(null);
		Config.COMMON_SPEC.acceptConfig(null);
	}

	@Test
	void previewIsTransientAndLeavesFreshStackUnchanged() {
		ItemStack shulker = new ItemStack(ModBlocks.SHULKER_BOX_ITEM.get());
		ItemStack original = shulker.copy();
		try (MockedStatic<ItemContentsStorage> contents = mockStatic(ItemContentsStorage.class)) {
			ShulkerBoxItem item = (ShulkerBoxItem) shulker.getItem();
			assertEquals(ShulkerBoxItem.StashResult.SPACE, item.getItemStashable(shulker, new ItemStack(Items.DIAMOND)));
			assertEquals(ShulkerBoxItem.StashResult.SPACE, item.getItemStashable(shulker, new ItemStack(Items.DIAMOND)));
			assertEquals(ShulkerBoxItem.StashResult.NO_SPACE, item.getItemStashable(shulker, new ItemStack(Items.SHULKER_BOX)));
			contents.verifyNoInteractions();
		}
		assertTrue(ItemStack.isSameItemSameTags(original, shulker));
	}

	@Test
	void linkedStashUsesCanonicalHostForSimulationAndExecution() {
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
			assertTrue(((ShulkerBoxItem) shulker.getItem()).stash(shulker, incoming, true).isEmpty());
			assertTrue(((ShulkerBoxItem) shulker.getItem()).stash(shulker, incoming, false).isEmpty());
			verify(inventory).insertItem(incoming, true);
			verify(inventory).insertItem(incoming, false);
			assertTrue(StorageBlockItem.getContentsUuid(shulker).isEmpty());
			stackStorage.verifyNoInteractions();
		}
	}

	@Test
	void staleEndpointCannotFallBackToOrdinaryContents() {
		ItemStack shulker = endpoint();
		ItemStack incoming = new ItemStack(Items.DIAMOND, 7);
		try (MockedStatic<StorageLinkedStorageResolver> resolver = mockStatic(StorageLinkedStorageResolver.class);
				MockedStatic<StackStorageWrapper> stackStorage = mockStatic(StackStorageWrapper.class)) {
			resolver.when(() -> StorageLinkedStorageResolver.resolveServerCanonicalHost(shulker)).thenReturn(Optional.empty());
			assertEquals(7, ((ShulkerBoxItem) shulker.getItem()).stash(shulker, incoming, false).getCount());
			assertTrue(StorageBlockItem.getContentsUuid(shulker).isEmpty());
			stackStorage.verifyNoInteractions();
		}
	}

	private static ItemStack endpoint() {
		ItemStack shulker = new ItemStack(ModBlocks.SHULKER_BOX_ITEM.get());
		LinkedStorageStackData.setEndpoint(shulker, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		return shulker;
	}
}
