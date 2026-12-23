package net.p3pp3rf1y.sophisticatedstorage.settings;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.p3pp3rf1y.sophisticatedcore.settings.ISettingsCategory;

import javax.annotation.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

public final class FluidMemorySettingsCategory implements ISettingsCategory<FluidMemorySettingsCategory> {
	public static final String NAME = "fluidMemory";
	private static final String FLUID_TAG = "fluid";
	private final Supplier<HolderLookup.Provider> registries;
	private final Consumer<CompoundTag> saveNbt;
	private CompoundTag categoryNbt;
	@Nullable
	private SimpleFluidContent remembered;

	public FluidMemorySettingsCategory(CompoundTag categoryNbt, Consumer<CompoundTag> saveNbt, Supplier<HolderLookup.Provider> registries) {
		this.categoryNbt = categoryNbt;
		this.registries = registries;
		this.saveNbt = saveNbt;
	}

	public boolean isInitialized() {
		return categoryNbt.contains(FLUID_TAG);
	}

	public SimpleFluidContent getRemembered() {
		if (remembered == null) {
			remembered = isInitialized() ? readIdentity(categoryNbt, registries.get()) : SimpleFluidContent.EMPTY;
		}
		return remembered;
	}

	public boolean setRemembered(FluidStack fluid) {
		SimpleFluidContent identity = SimpleFluidContent.copyOf(fluid.copyWithAmount(1));
		if (isInitialized() && identity.equals(getRemembered())) {
			return false;
		}
		categoryNbt = writeIdentity(identity, registries.get());
		remembered = identity;
		saveNbt.accept(categoryNbt);
		return true;
	}

	public static SimpleFluidContent readIdentity(CompoundTag categoryNbt, HolderLookup.Provider registries) {
		return SimpleFluidContent.copyOf(FluidStack.parseOptional(registries, categoryNbt.getCompound(FLUID_TAG)).copyWithAmount(1));
	}

	public static CompoundTag writeIdentity(SimpleFluidContent identity, HolderLookup.Provider registries) {
		CompoundTag categoryNbt = new CompoundTag();
		categoryNbt.put(FLUID_TAG, identity.isEmpty() ? new CompoundTag() : identity.copy().copyWithAmount(1).save(registries));
		return categoryNbt;
	}

	@Override
	public void reloadFrom(CompoundTag categoryNbt) {
		this.categoryNbt = categoryNbt;
		remembered = null;
	}

	@Override
	public void overwriteWith(FluidMemorySettingsCategory otherCategory) {
		setRemembered(otherCategory.getRemembered().copy());
	}

	@Override
	public boolean isLargerThanNumberOfSlots(int slots) {
		return false;
	}

	@Override
	public void copyTo(FluidMemorySettingsCategory otherCategory, int startFromSlot, int slotOffset) {
	}

	@Override
	public void deleteSlotSettingsFrom(int slotIndex) {
	}
}
