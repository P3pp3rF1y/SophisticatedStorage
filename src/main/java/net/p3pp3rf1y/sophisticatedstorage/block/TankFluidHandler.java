package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageFluidHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.voiding.VoidType;
import net.p3pp3rf1y.sophisticatedstorage.settings.FluidMemorySettingsCategory;

import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

public final class TankFluidHandler implements IStorageFluidHandler {
	static final String FLUID_TAG = "fluid";
	private final IntSupplier capacity;
	private final IntSupplier maxTransfer;
	private final Supplier<ItemStack> container;
	private final BooleanSupplier locked;
	private final FluidMemorySettingsCategory memory;
	private final BiPredicate<FluidStack, VoidType> shouldVoid;
	private final Runnable persist;
	private final Runnable synchronize;
	private FluidStack contents = FluidStack.EMPTY;
	private FluidStack synchronizedContents = FluidStack.EMPTY;
	private int synchronizedLevel = -1;

	public TankFluidHandler(IntSupplier capacity, IntSupplier maxTransfer, Supplier<ItemStack> container, BooleanSupplier locked,
			FluidMemorySettingsCategory memory, BiPredicate<FluidStack, VoidType> shouldVoid, Runnable persist, Runnable synchronize) {
		this.capacity = capacity;
		this.maxTransfer = maxTransfer;
		this.container = container;
		this.shouldVoid = shouldVoid;
		this.persist = persist;
		this.synchronize = synchronize;
		this.locked = locked;
		this.memory = memory;
	}

	static IStorageFluidHandler access(Supplier<TankFluidHandler> handler, BooleanSupplier endpointLocked, boolean playerInsertion) {
		return new Access(handler, endpointLocked, playerInsertion);
	}

	void updateLockMemory(boolean locked) {
		FluidStack remembered = locked ? contents.isEmpty() ? memory.getRemembered().copy() : contents : FluidStack.EMPTY;
		if (memory.setRemembered(remembered)) {
			onContentsChanged(true);
		}
	}

	@Override
	public ItemStack getContainer() {
		return container.get();
	}

	@Override
	public int getTanks() {
		return 1;
	}

	@Override
	public FluidStack getFluidInTank(int tank) {
		return contents.copy();
	}

	@Override
	public int getTankCapacity(int tank) {
		return capacity.getAsInt();
	}

	@Override
	public boolean isFluidValid(int tank, FluidStack stack) {
		return isFluidValid(stack, locked.getAsBoolean(), false);
	}

	private boolean isFluidValid(FluidStack stack, boolean locked, boolean playerInsertion) {
		if (stack.isEmpty() || !contents.isEmpty() && !FluidStack.isSameFluidSameComponents(contents, stack)) {
			return false;
		}
		SimpleFluidContent remembered = memory.getRemembered();
		if (!remembered.isEmpty()) {
			return remembered.isSameFluidSameComponents(stack);
		}
		return !locked || playerInsertion || !contents.isEmpty();
	}

	@Override
	public int fill(FluidStack resource, FluidAction action) {
		return fill(resource, action, true);
	}

	@Override
	public int fill(FluidStack resource, FluidAction action, boolean ignoreInOutLimit) {
		return fill(resource, action, ignoreInOutLimit, locked.getAsBoolean(), false);
	}

	int fill(FluidStack resource, FluidAction action, boolean ignoreInOutLimit, boolean locked, boolean playerInsertion) {
		if (!isFluidValid(resource, locked, playerInsertion)) {
			return 0;
		}
		int requested = ignoreInOutLimit ? resource.getAmount() : Math.min(resource.getAmount(), maxTransfer.getAsInt());
		if (shouldVoid.test(resource, VoidType.ALWAYS)) {
			return requested;
		}
		int filled = Math.min(requested, Math.max(0, capacity.getAsInt() - contents.getAmount()));
		if (action.execute() && filled > 0) {
			contents = resource.copyWithAmount(contents.getAmount() + filled);
			boolean learned = locked && playerInsertion && memory.getRemembered().isEmpty() && memory.setRemembered(resource);
			onContentsChanged(learned);
		}
		return shouldVoid.test(resource, VoidType.STORAGE_OVERFLOW) || shouldVoid.test(resource, VoidType.SLOT_OVERFLOW) ? requested : filled;
	}

	@Override
	public FluidStack drain(FluidStack resource, FluidAction action) {
		return drain(resource, action, true);
	}

	@Override
	public FluidStack drain(FluidStack resource, FluidAction action, boolean ignoreInOutLimit) {
		return !resource.isEmpty() && FluidStack.isSameFluidSameComponents(contents, resource)
				? drain(resource.getAmount(), action, ignoreInOutLimit)
				: FluidStack.EMPTY;
	}

	@Override
	public FluidStack drain(int maxDrain, FluidAction action) {
		return drain(maxDrain, action, true);
	}

	@Override
	public FluidStack drain(int maxDrain, FluidAction action, boolean ignoreInOutLimit) {
		if (maxDrain <= 0 || contents.isEmpty()) {
			return FluidStack.EMPTY;
		}
		int requested = ignoreInOutLimit ? maxDrain : Math.min(maxDrain, maxTransfer.getAsInt());
		FluidStack drained = contents.copyWithAmount(Math.min(requested, contents.getAmount()));
		if (action.execute() && !drained.isEmpty()) {
			contents.shrink(drained.getAmount());
			onContentsChanged(false);
		}
		return drained;
	}

	@Override
	public FluidStack drain(TagKey<Fluid> resourceTag, int maxDrain, FluidAction action, boolean ignoreInOutLimit) {
		return contents.is(resourceTag) ? drain(maxDrain, action, ignoreInOutLimit) : FluidStack.EMPTY;
	}

	@Override
	public int fill(TagKey<Fluid> fluidTag, int maxFill, Fluid fallbackFluid, FluidAction action, boolean ignoreInOutLimit) {
		return fill(fluidTag, maxFill, fallbackFluid, action, ignoreInOutLimit, locked.getAsBoolean(), false);
	}

	private int fill(TagKey<Fluid> fluidTag, int maxFill, Fluid fallbackFluid, FluidAction action, boolean ignoreInOutLimit, boolean locked,
			boolean playerInsertion) {
		FluidStack source = contents.isEmpty() ? memory.getRemembered().copy() : contents;
		return fill(source.is(fluidTag) ? source.copyWithAmount(maxFill) : new FluidStack(fallbackFluid, maxFill), action, ignoreInOutLimit, locked,
				playerInsertion);
	}

	public CompoundTag save(HolderLookup.Provider registries) {
		CompoundTag tag = new CompoundTag();
		if (!contents.isEmpty()) {
			tag.put(FLUID_TAG, contents.save(registries));
		}
		return tag;
	}

	public void load(HolderLookup.Provider registries, CompoundTag tag) {
		contents = FluidStack.parseOptional(registries, tag.getCompound(FLUID_TAG));
		synchronizedContents = FluidStack.EMPTY;
		synchronizedLevel = -1;
	}

	private void onContentsChanged(boolean memoryChanged) {
		persist.run();
		int level = (int) ((long) contents.getAmount() * 256 / Math.max(1, capacity.getAsInt()));
		if (memoryChanged || !FluidStack.isSameFluidSameComponents(contents, synchronizedContents) || level != synchronizedLevel) {
			synchronizedContents = contents.copy();
			synchronizedLevel = level;
			synchronize.run();
		}
	}

	private record Access(Supplier<TankFluidHandler> currentHandler, BooleanSupplier locked, boolean playerInsertion) implements IStorageFluidHandler {
		private TankFluidHandler handler() {
			return currentHandler.get();
		}

		@Override
		public ItemStack getContainer() {
			return handler().getContainer();
		}

		@Override
		public int getTanks() {
			return handler().getTanks();
		}

		@Override
		public FluidStack getFluidInTank(int tank) {
			return handler().getFluidInTank(tank);
		}

		@Override
		public int getTankCapacity(int tank) {
			return handler().getTankCapacity(tank);
		}

		@Override
		public boolean isFluidValid(int tank, FluidStack stack) {
			return handler().isFluidValid(stack, locked.getAsBoolean(), playerInsertion);
		}

		@Override
		public int fill(FluidStack resource, FluidAction action) {
			return fill(resource, action, true);
		}

		@Override
		public int fill(FluidStack resource, FluidAction action, boolean ignoreInOutLimit) {
			return handler().fill(resource, action, ignoreInOutLimit, locked.getAsBoolean(), playerInsertion);
		}

		@Override
		public int fill(TagKey<Fluid> tag, int maxFill, Fluid fallbackFluid, FluidAction action, boolean ignoreInOutLimit) {
			return handler().fill(tag, maxFill, fallbackFluid, action, ignoreInOutLimit, locked.getAsBoolean(), playerInsertion);
		}

		@Override
		public FluidStack drain(FluidStack resource, FluidAction action) {
			return drain(resource, action, true);
		}

		@Override
		public FluidStack drain(FluidStack resource, FluidAction action, boolean ignoreInOutLimit) {
			return handler().drain(resource, action, ignoreInOutLimit);
		}

		@Override
		public FluidStack drain(int maxDrain, FluidAction action) {
			return drain(maxDrain, action, true);
		}

		@Override
		public FluidStack drain(int maxDrain, FluidAction action, boolean ignoreInOutLimit) {
			return handler().drain(maxDrain, action, ignoreInOutLimit);
		}

		@Override
		public FluidStack drain(TagKey<Fluid> tag, int maxDrain, FluidAction action, boolean ignoreInOutLimit) {
			return handler().drain(tag, maxDrain, action, ignoreInOutLimit);
		}
	}
}
