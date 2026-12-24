package net.p3pp3rf1y.sophisticatedstorage.settings;

import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.fluids.FluidStack;
import net.p3pp3rf1y.sophisticatedcore.settings.ISettingsCategory;

import javax.annotation.Nullable;

import java.util.function.Consumer;

public final class FluidMemorySettingsCategory implements ISettingsCategory<FluidMemorySettingsCategory> {
	public static final String NAME = "fluidMemory";
	private static final String FLUID_TAG = "fluid";
	private final Consumer<CompoundTag> saveNbt;
	private CompoundTag categoryNbt;
	@Nullable
	private FluidStack remembered;

	public FluidMemorySettingsCategory(CompoundTag categoryNbt, Consumer<CompoundTag> saveNbt) {
		this.categoryNbt = categoryNbt;
		this.saveNbt = saveNbt;
	}

	public boolean isInitialized() {
		return categoryNbt.contains(FLUID_TAG);
	}

	public FluidStack getRemembered() {
		if (remembered == null) {
			remembered = isInitialized() ? readIdentity(categoryNbt) : FluidStack.EMPTY;
		}
		return remembered.isEmpty() ? FluidStack.EMPTY : remembered.copy();
	}

	public boolean setRemembered(FluidStack fluid) {
		FluidStack identity = fluid.isEmpty() ? FluidStack.EMPTY : new FluidStack(fluid, 1);
		if (isInitialized() && identity.isFluidEqual(getRemembered())) {
			return false;
		}
		categoryNbt = writeIdentity(identity);
		remembered = identity;
		saveNbt.accept(categoryNbt);
		return true;
	}

	public static FluidStack readIdentity(CompoundTag categoryNbt) {
		FluidStack fluid = FluidStack.loadFluidStackFromNBT(categoryNbt.getCompound(FLUID_TAG));
		return fluid.isEmpty() ? FluidStack.EMPTY : new FluidStack(fluid, 1);
	}

	public static CompoundTag writeIdentity(FluidStack identity) {
		CompoundTag categoryNbt = new CompoundTag();
		categoryNbt.put(FLUID_TAG, identity.isEmpty() ? new CompoundTag() : new FluidStack(identity, 1).writeToNBT(new CompoundTag()));
		return categoryNbt;
	}

	@Override
	public void reloadFrom(CompoundTag categoryNbt) {
		this.categoryNbt = categoryNbt;
		remembered = null;
	}

	@Override
	public void overwriteWith(FluidMemorySettingsCategory otherCategory) {
		setRemembered(otherCategory.getRemembered());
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
