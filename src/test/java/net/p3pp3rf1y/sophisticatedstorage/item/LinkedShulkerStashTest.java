package net.p3pp3rf1y.sophisticatedstorage.item;

import com.electronwill.nightconfig.core.CommentedConfig;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.inventory.ITrackedContentsItemResourceHandler;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.block.ItemContentsStorage;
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
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LinkedShulkerStashTest {
	@BeforeAll
	static void setup() throws ReflectiveOperationException {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		Items.DIAMOND.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		Items.SHULKER_BOX.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModBlocks.SHULKER_BOX_ITEM.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		loadConfig(Config.SERVER_SPEC);
		loadConfig(Config.COMMON_SPEC);
	}

	@AfterAll
	static void unloadConfig() {
		Config.SERVER_SPEC.acceptConfig(null);
		Config.COMMON_SPEC.acceptConfig(null);
	}

	@Test
	void stashUsesCanonicalHandlerForSimulationAndExecutionWithoutCreatingStackStorage() {
		ItemStack shulker = endpoint();
		ItemResource incoming = ItemResource.of(Items.DIAMOND);
		IStorageWrapper host = mock(IStorageWrapper.class);
		ITrackedContentsItemResourceHandler inventory = mock(ITrackedContentsItemResourceHandler.class);
		when(host.getInventoryForUpgradeProcessing()).thenReturn(inventory);
		when(inventory.insert(eq(incoming), eq(7), any())).thenReturn(7);
		try (MockedStatic<StorageLinkedStorageResolver> resolver = mockStatic(StorageLinkedStorageResolver.class);
				MockedStatic<StackStorageWrapper> stackStorage = mockStatic(StackStorageWrapper.class)) {
			resolver.when(() -> StorageLinkedStorageResolver.resolveServerCanonicalHost(shulker)).thenReturn(Optional.of(host));

			try (Transaction simulation = Transaction.openRoot()) {
				assertEquals(7, ((ShulkerBoxItem) shulker.getItem()).stash(registries(), shulker, incoming, 7, simulation));
			}
			try (Transaction execution = Transaction.openRoot()) {
				assertEquals(7, ((ShulkerBoxItem) shulker.getItem()).stash(registries(), shulker, incoming, 7, execution));
				execution.commit();
			}

			verify(inventory, times(2)).insert(eq(incoming), eq(7), any());
			assertFalse(shulker.has(ModCoreDataComponents.STORAGE_UUID));
			stackStorage.verifyNoInteractions();
		}
	}

	@Test
	void stashRejectsStaleEndpointWithoutFallingBackToOrdinaryContents() {
		ItemStack shulker = endpoint();
		try (MockedStatic<StorageLinkedStorageResolver> resolver = mockStatic(StorageLinkedStorageResolver.class);
				MockedStatic<StackStorageWrapper> stackStorage = mockStatic(StackStorageWrapper.class)) {
			resolver.when(() -> StorageLinkedStorageResolver.resolveServerCanonicalHost(shulker)).thenReturn(Optional.empty());

			try (Transaction tx = Transaction.openRoot()) {
				assertEquals(0, ((ShulkerBoxItem) shulker.getItem()).stash(registries(), shulker, ItemResource.of(Items.DIAMOND), 7, tx));
			}
			assertFalse(shulker.has(ModCoreDataComponents.STORAGE_UUID));
			stackStorage.verifyNoInteractions();
		}
	}

	@Test
	void getItemStashablePreviewDoesNotCreateContentsIdentityForFreshShulker() {
		ItemStack shulker = ordinaryShulker();
		ItemStack original = shulker.copy();

		try (MockedStatic<ItemContentsStorage> contentsStorage = mockStatic(ItemContentsStorage.class)) {
			ShulkerBoxItem.StashResult first = ((ShulkerBoxItem) shulker.getItem()).getItemStashable(registries(), shulker, new ItemStack(Items.DIAMOND));
			ShulkerBoxItem.StashResult second = ((ShulkerBoxItem) shulker.getItem()).getItemStashable(registries(), shulker, new ItemStack(Items.DIAMOND));
			ShulkerBoxItem.StashResult nestedVanillaShulker = ((ShulkerBoxItem) shulker.getItem()).getItemStashable(registries(), shulker,
					new ItemStack(Items.SHULKER_BOX));

			assertEquals(ShulkerBoxItem.StashResult.SPACE, first);
			assertEquals(ShulkerBoxItem.StashResult.SPACE, second);
			assertEquals(ShulkerBoxItem.StashResult.NO_SPACE, nestedVanillaShulker);
			contentsStorage.verifyNoInteractions();
		}
		assertTrue(ItemStack.matches(original, shulker));
	}

	@Test
	void stashCreatesPersistentContentsForFreshShulker() {
		ItemStack shulker = ordinaryShulker();
		ItemResource diamonds = ItemResource.of(Items.DIAMOND);

		try (Transaction tx = Transaction.openRoot()) {
			assertEquals(3, ((ShulkerBoxItem) shulker.getItem()).stash(registries(), shulker, diamonds, 3, tx));
			tx.commit();
		}
		UUID uuid = shulker.get(ModCoreDataComponents.STORAGE_UUID);

		assertNotNull(uuid);
		var storedStacks = ItemContentsStorage.get().findContents(uuid).orElseThrow().inventory().stacks().stream().filter(stack -> !stack.isEmpty()).toList();
		assertEquals(3, storedStacks.stream().mapToInt(ItemStack::getCount).sum());
		assertTrue(storedStacks.stream().allMatch(stack -> stack.is(Items.DIAMOND)));
	}

	private static RegistryAccess registries() {
		return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
	}

	private static ItemStack endpoint() {
		ItemStack shulker = new ItemStack(ModBlocks.SHULKER_BOX_ITEM.get());
		shulker.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		return shulker;
	}

	private static ItemStack ordinaryShulker() {
		return new ItemStack(ModBlocks.SHULKER_BOX_ITEM.get());
	}

	private static void loadConfig(ModConfigSpec spec) throws ReflectiveOperationException {
		CommentedConfig config = CommentedConfig.inMemory();
		spec.correct(config);
		Constructor<?> constructor = Class.forName("net.neoforged.fml.config.LoadedConfig").getDeclaredConstructor(CommentedConfig.class, Path.class,
				ModConfig.class);
		constructor.setAccessible(true);
		spec.acceptConfig((IConfigSpec.ILoadedConfig) constructor.newInstance(config, null, null));
	}
}
