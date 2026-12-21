package net.p3pp3rf1y.sophisticatedstorage.init;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.registries.DependentDeferredRegister;
import net.p3pp3rf1y.sophisticatedstorage.SophisticatedStorage;
import net.p3pp3rf1y.sophisticatedstorage.client.gui.*;
import net.p3pp3rf1y.sophisticatedstorage.common.gui.TankContainerMenu;

public class ModBlocksClient {
	private static final DependentDeferredRegister.MenuScreen MENU_SCREENS = DependentDeferredRegister.createMenuScreens(SophisticatedStorage.MOD_ID);

	private ModBlocksClient() {
	}

	public static void init(IEventBus modBus) {
		MENU_SCREENS.<TankContainerMenu, TankScreen<TankContainerMenu>>registerScreen(ModBlocks.TANK_CONTAINER_TYPE, TankScreen::new);
		MENU_SCREENS.registerScreen(ModBlocks.STORAGE_CONTAINER_TYPE, StorageScreen::constructScreen);
		MENU_SCREENS.registerScreen(ModBlocks.SETTINGS_CONTAINER_TYPE, StorageSettingsScreen::constructScreen);
		MENU_SCREENS.registerScreen(ModBlocks.LIMITED_BARREL_CONTAINER_TYPE, LimitedBarrelScreen::new);
		MENU_SCREENS.registerScreen(ModBlocks.LIMITED_BARREL_SETTINGS_CONTAINER_TYPE, LimitedBarrelSettingsScreen::new);
		MENU_SCREENS.registerScreen(ModBlocks.DECORATION_TABLE_CONTAINER_TYPE, DecorationTableScreen::new);
		MENU_SCREENS.register(modBus);
	}
}
