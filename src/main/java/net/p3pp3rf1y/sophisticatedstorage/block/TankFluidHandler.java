package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageFluidHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.voiding.VoidType;
import net.p3pp3rf1y.sophisticatedstorage.settings.FluidMemorySettingsCategory;

import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

public final class TankFluidHandler implements IStorageFluidHandler {
	static final String FLUID_TAG = "fluid";
	private final IntSupplier capacity;
	private final IntSupplier maxTransfer;
	private final Supplier<ItemStack> container;
	private final BooleanSupplier locked;
	private final FluidMemorySettingsCategory memory;
	private final BiPredicate<FluidResource, VoidType> shouldVoid;
	private final Consumer<FluidStack> persist;
	private final Runnable synchronize;
	private record State(FluidStack contents, FluidResource pendingMemory) {
	}

	private final SnapshotJournal<State> journal = new SnapshotJournal<>() {
		@Override
		protected State createSnapshot() {
			return new State(contents.copy(), pendingMemory);
		}

		@Override
		protected void revertToSnapshot(State snapshot) {
			contents = snapshot.contents();
			pendingMemory = snapshot.pendingMemory();
		}

		@Override
		protected void onRootCommit(State originalState) {
			boolean learned = !pendingMemory.isEmpty() && memory.setRemembered(pendingMemory.toStack(1));
			pendingMemory = FluidResource.EMPTY;
			onContentsChanged(learned);
		}
	};
	private FluidStack contents = FluidStack.EMPTY;
	private FluidResource pendingMemory = FluidResource.EMPTY;
	private FluidStack synchronizedContents = FluidStack.EMPTY;
	private int synchronizedLevel = -1;

	public TankFluidHandler(IntSupplier capacity, IntSupplier maxTransfer, Supplier<ItemStack> container, BooleanSupplier locked,
			FluidMemorySettingsCategory memory, BiPredicate<FluidResource, VoidType> shouldVoid, Consumer<FluidStack> persist, Runnable synchronize) {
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

	public ItemStack getContainer() {
		return container.get();
	}

	@Override
	public int size() {
		return 1;
	}

	@Override
	public FluidResource getResource(int index) {
		return FluidResource.of(contents);
	}

	@Override
	public long getAmountAsLong(int index) {
		return contents.getAmount();
	}

	@Override
	public long getCapacityAsLong(int index, FluidResource resource) {
		return capacity.getAsInt();
	}

	public FluidStack getFluidInTank(int tank) {
		return contents.copy();
	}

	public int getTankCapacity(int tank) {
		return capacity.getAsInt();
	}

	@Override
	public boolean isValid(int index, FluidResource resource) {
		return isValid(index, resource, locked.getAsBoolean(), false);
	}

	private boolean isValid(int index, FluidResource resource, boolean endpointLocked, boolean playerInsertion) {
		if (index != 0 || resource.isEmpty() || !contents.isEmpty() && !resource.matches(contents)) {
			return false;
		}
		FluidResource remembered = getRemembered();
		return remembered.isEmpty() ? !endpointLocked || playerInsertion || !contents.isEmpty() : remembered.equals(resource);
	}

	private FluidResource getRemembered() {
		return pendingMemory.isEmpty() ? FluidResource.of(memory.getRemembered().copy()) : pendingMemory;
	}

	@Override
	public int insert(int index, FluidResource resource, int amount, TransactionContext tx) {
		return insert(index, resource, amount, tx, true);
	}

	@Override
	public int insert(int index, FluidResource resource, int amount, TransactionContext tx, boolean ignoreInOutLimit) {
		return insert(index, resource, amount, tx, ignoreInOutLimit, locked.getAsBoolean(), false);
	}

	private int insert(int index, FluidResource resource, int amount, TransactionContext tx, boolean ignoreInOutLimit, boolean endpointLocked,
			boolean playerInsertion) {
		if (!isValid(index, resource, endpointLocked, playerInsertion) || amount <= 0) {
			return 0;
		}
		int requested = ignoreInOutLimit ? amount : Math.min(amount, maxTransfer.getAsInt());
		if (shouldVoid.test(resource, VoidType.ALWAYS)) {
			return requested;
		}
		int filled = Math.min(requested, Math.max(0, capacity.getAsInt() - contents.getAmount()));
		if (filled > 0) {
			journal.updateSnapshots(tx);
			contents = contents.isEmpty() ? resource.toStack(filled) : contents.copyWithAmount(contents.getAmount() + filled);
			if (endpointLocked && playerInsertion && getRemembered().isEmpty()) {
				pendingMemory = resource;
			}
		}
		return shouldVoid.test(resource, VoidType.STORAGE_OVERFLOW) || shouldVoid.test(resource, VoidType.SLOT_OVERFLOW) ? requested : filled;
	}

	@Override
	public int extract(int index, FluidResource resource, int amount, TransactionContext tx) {
		return extract(index, resource, amount, tx, true);
	}

	@Override
	public int extract(int index, FluidResource resource, int amount, TransactionContext tx, boolean ignoreInOutLimit) {
		if (index != 0 || amount <= 0 || contents.isEmpty() || !resource.matches(contents)) {
			return 0;
		}
		int requested = ignoreInOutLimit ? amount : Math.min(amount, maxTransfer.getAsInt());
		int drained = Math.min(requested, contents.getAmount());
		if (drained > 0) {
			journal.updateSnapshots(tx);
			contents = contents.copyWithAmount(contents.getAmount() - drained);
		}
		return drained;
	}

	@Override
	public int insert(TagKey<Fluid> tag, int amount, Fluid fallback, TransactionContext tx, boolean ignoreInOutLimit) {
		return insert(tag, amount, fallback, tx, ignoreInOutLimit, locked.getAsBoolean(), false);
	}

	private int insert(TagKey<Fluid> tag, int amount, Fluid fallback, TransactionContext tx, boolean ignoreInOutLimit, boolean endpointLocked,
			boolean playerInsertion) {
		FluidResource resource = contents.isEmpty() ? getRemembered() : FluidResource.of(contents);
		return insert(0, resource.is(tag) ? resource : FluidResource.of(fallback), amount, tx, ignoreInOutLimit, endpointLocked, playerInsertion);
	}

	public CompoundTag save(RegistryAccess registries) {
		CompoundTag tag = new CompoundTag();
		if (!contents.isEmpty()) {
			tag.put(FLUID_TAG, FluidStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), contents).getOrThrow());
		}
		return tag;
	}

	public void load(RegistryAccess registries, CompoundTag tag) {
		load(tag.get(FLUID_TAG) == null
				? FluidStack.EMPTY
				: FluidStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag.get(FLUID_TAG)).result().orElse(FluidStack.EMPTY));
	}

	void load(FluidStack fluid) {
		contents = fluid.copy();
		pendingMemory = FluidResource.EMPTY;
		synchronizedContents = FluidStack.EMPTY;
		synchronizedLevel = -1;
	}

	private void onContentsChanged(boolean memoryChanged) {
		persist.accept(contents.copy());
		int level = (int) ((long) contents.getAmount() * 256 / Math.max(1, capacity.getAsInt()));
		if (memoryChanged || !FluidStack.isSameFluidSameComponents(contents, synchronizedContents) || level != synchronizedLevel) {
			synchronizedContents = contents.copy();
			synchronizedLevel = level;
			synchronize.run();
		}
	}

	private record Access(Supplier<TankFluidHandler> handler, BooleanSupplier locked, boolean playerInsertion) implements IStorageFluidHandler {
		@Override
		public int size() {
			return 1;
		}

		@Override
		public FluidResource getResource(int index) {
			return handler.get().getResource(index);
		}

		@Override
		public long getAmountAsLong(int index) {
			return handler.get().getAmountAsLong(index);
		}

		@Override
		public long getCapacityAsLong(int index, FluidResource resource) {
			return handler.get().getCapacityAsLong(index, resource);
		}

		@Override
		public boolean isValid(int index, FluidResource resource) {
			return handler.get().isValid(index, resource, locked.getAsBoolean(), playerInsertion);
		}

		@Override
		public int insert(int index, FluidResource resource, int amount, TransactionContext tx) {
			return insert(index, resource, amount, tx, true);
		}

		@Override
		public int insert(int index, FluidResource resource, int amount, TransactionContext tx, boolean ignoreInOutLimit) {
			return handler.get().insert(index, resource, amount, tx, ignoreInOutLimit, locked.getAsBoolean(), playerInsertion);
		}

		@Override
		public int insert(TagKey<Fluid> tag, int amount, Fluid fallback, TransactionContext tx, boolean ignoreInOutLimit) {
			return handler.get().insert(tag, amount, fallback, tx, ignoreInOutLimit, locked.getAsBoolean(), playerInsertion);
		}

		@Override
		public int extract(int index, FluidResource resource, int amount, TransactionContext tx) {
			return extract(index, resource, amount, tx, true);
		}

		@Override
		public int extract(int index, FluidResource resource, int amount, TransactionContext tx, boolean ignoreInOutLimit) {
			return handler.get().extract(index, resource, amount, tx, ignoreInOutLimit);
		}
	}
}
