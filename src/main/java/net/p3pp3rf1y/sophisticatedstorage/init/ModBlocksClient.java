package net.p3pp3rf1y.sophisticatedstorage.init;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.p3pp3rf1y.sophisticatedcore.compat.trashslot.TrashSlotScreenRegistry;
import net.p3pp3rf1y.sophisticatedstorage.client.gui.*;
import net.p3pp3rf1y.sophisticatedstorage.client.gui.StorageSettingsTabControl;
import net.p3pp3rf1y.sophisticatedstorage.common.gui.TankContainerMenu;

public class ModBlocksClient {
	private ModBlocksClient() {
	}

	public static void init(IEventBus modBus) {
		modBus.addListener(ModBlocksClient::onMenuScreenRegister);
	}

	private static void onMenuScreenRegister(RegisterMenuScreensEvent event) {
		StorageSettingsTabControl.registerFactories();
		event.register(ModBlocks.STORAGE_CONTAINER_TYPE.get(), StorageScreen::constructScreen);
		event.<TankContainerMenu, TankScreen<TankContainerMenu>>register(ModBlocks.TANK_CONTAINER_TYPE.get(), TankScreen::new);
		event.register(ModBlocks.SETTINGS_CONTAINER_TYPE.get(), StorageSettingsScreen::constructScreen);
		event.register(ModBlocks.LIMITED_BARREL_CONTAINER_TYPE.get(), LimitedBarrelScreen::new);
		event.register(ModBlocks.LIMITED_BARREL_SETTINGS_CONTAINER_TYPE.get(), LimitedBarrelSettingsScreen::new);
		event.register(ModBlocks.DECORATION_TABLE_CONTAINER_TYPE.get(), DecorationTableScreen::new);

		TrashSlotScreenRegistry.registerScreen(StorageScreen.class);
	}
}
