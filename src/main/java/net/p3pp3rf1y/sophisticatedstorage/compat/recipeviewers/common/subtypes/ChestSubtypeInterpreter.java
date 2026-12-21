package net.p3pp3rf1y.sophisticatedstorage.compat.recipeviewers.common.subtypes;

import net.p3pp3rf1y.sophisticatedcore.compat.recipeviewers.common.subtypes.PropertyBasedSubtypeInterpreter;
import net.p3pp3rf1y.sophisticatedstorage.item.ChestBlockItem;
import net.p3pp3rf1y.sophisticatedstorage.item.StorageBlockItem;
import net.p3pp3rf1y.sophisticatedstorage.item.WoodStorageBlockItem;

public class ChestSubtypeInterpreter extends PropertyBasedSubtypeInterpreter {
	public ChestSubtypeInterpreter() {
		addOptionalProperty(WoodStorageBlockItem::getWoodTypeName, "woodName", name -> name);
		addOptionalProperty(StorageBlockItem::getMainColorFromComponentHolder, "mainColor", String::valueOf);
		addOptionalProperty(StorageBlockItem::getAccentColorFromComponentHolder, "accentColor", String::valueOf);
		addProperty(ChestBlockItem::isDoubleChest, "doubleChest", String::valueOf);
	}
}
