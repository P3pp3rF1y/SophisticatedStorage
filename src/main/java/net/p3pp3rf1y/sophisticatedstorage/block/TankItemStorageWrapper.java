package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.util.thread.SidedThreadGroups;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.inventory.ContainerContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ClientLinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupsSavedData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageHostDescriptor;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeHandler;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.item.TankBlockItem;

import javax.annotation.Nullable;

import java.util.function.Supplier;
import java.util.stream.IntStream;

public class TankItemStorageWrapper extends TankStorageWrapper {
	private final ItemStack stack;
	private boolean loading = true;
	private Runnable onChanged = () -> {
	};

	public TankItemStorageWrapper(ItemStack stack) {
		this(stack, () -> {
		});
	}

	public TankItemStorageWrapper(ItemStack stack, Runnable onChanged) {
		super(() -> {
		}, () -> {
		}, () -> ((TankBlock) ((TankBlockItem) stack.getItem()).getBlock()).getTier(), () -> stack.getOrDefault(ModDataComponents.TANK_HEIGHT, 1),
				() -> stack.getOrDefault(ModDataComponents.LOCKED, false));
		this.stack = stack;
		LinkedStorageEndpointData endpoint = stack.get(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT);
		if (endpoint == null) {
			loadPartition(TankItemContents.read(stack));
			contentsUuid = stack.get(ModCoreDataComponents.STORAGE_UUID);
		} else if (Thread.currentThread().getThreadGroup() == SidedThreadGroups.SERVER) {
			MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
			if (server != null) {
				LinkedStorageGroupsSavedData.get(server.overworld()).manager().resolveVirtualHost(endpoint, false).filter(TankStorageWrapper.class::isInstance)
						.map(TankStorageWrapper.class::cast).ifPresent(this::setLinkedStorage);
			}
		} else {
			ClientLinkedStorageContents.getContents(endpoint.groupId())
					.ifPresent(contents -> ClientLinkedStorageContents.getHostDescriptor(endpoint.groupId())
							.filter(descriptor -> TankLinkedStorageHostWrapper.FACTORY_ID.toString()
									.equals(descriptor.getStringOr(LinkedStorageHostDescriptor.FACTORY_ID_TAG, "")))
							.map(descriptor -> descriptor.getCompoundOrEmpty(LinkedStorageHostDescriptor.VIRTUAL_CARRIER_TAG))
							.ifPresent(carrier -> setLinkedStorage(TankLinkedStorageHostWrapper.create(contents, carrier))));
		}
		this.onChanged = onChanged;
		loading = false;
	}

	@Nullable
	public static ResourceHandler<FluidResource> getCapability(ItemStack stack) {
		if (stack.getOrDefault(ModDataComponents.PACKED, false) || RegistryHelper.getRegistryAccess().isEmpty()) {
			return null;
		}
		return new ItemFluidHandler(new Supplier<>() {
			private ItemStack localSnapshot = ItemStack.EMPTY;
			@Nullable
			private ResourceHandler<FluidResource> localAccess;

			@Override
			public ResourceHandler<FluidResource> get() {
				if (stack.getCount() != 1) {
					return null;
				}
				if (!stack.has(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT)) {
					if (localAccess == null || !ItemStack.isSameItemSameComponents(localSnapshot, stack)) {
						localSnapshot = stack.copy();
						localAccess = new TankItemStorageWrapper(stack).getFluidAccess(() -> false, false);
					}
					return localAccess;
				}
				localAccess = null;
				TankItemStorageWrapper wrapper = new TankItemStorageWrapper(stack);
				return wrapper.getLinkedStorage().isEmpty() ? null : wrapper.getFluidAccess(() -> stack.getOrDefault(ModDataComponents.LOCKED, false), false);
			}
		});
	}

	private record ItemFluidHandler(Supplier<ResourceHandler<FluidResource>> delegateSupplier) implements ResourceHandler<FluidResource> {
		@Override
		public int size() {
			ResourceHandler<FluidResource> delegate = delegateSupplier.get();
			return delegate == null ? 0 : delegate.size();
		}

		@Override
		public FluidResource getResource(int index) {
			ResourceHandler<FluidResource> delegate = delegateSupplier.get();
			return delegate == null ? FluidResource.EMPTY : delegate.getResource(index);
		}

		@Override
		public long getAmountAsLong(int index) {
			ResourceHandler<FluidResource> delegate = delegateSupplier.get();
			return delegate == null ? 0 : delegate.getAmountAsLong(index);
		}

		@Override
		public long getCapacityAsLong(int index, FluidResource resource) {
			ResourceHandler<FluidResource> delegate = delegateSupplier.get();
			return delegate == null ? 0 : delegate.getCapacityAsLong(index, resource);
		}

		@Override
		public boolean isValid(int index, FluidResource resource) {
			ResourceHandler<FluidResource> delegate = delegateSupplier.get();
			return delegate != null && delegate.isValid(index, resource);
		}

		@Override
		public int insert(int index, FluidResource resource, int amount, TransactionContext transaction) {
			ResourceHandler<FluidResource> delegate = delegateSupplier.get();
			return delegate == null ? 0 : delegate.insert(index, resource, amount, transaction);
		}

		@Override
		public int insert(FluidResource resource, int amount, TransactionContext transaction) {
			ResourceHandler<FluidResource> delegate = delegateSupplier.get();
			return delegate == null ? 0 : delegate.insert(resource, amount, transaction);
		}

		@Override
		public int extract(int index, FluidResource resource, int amount, TransactionContext transaction) {
			ResourceHandler<FluidResource> delegate = delegateSupplier.get();
			return delegate == null ? 0 : delegate.extract(index, resource, amount, transaction);
		}

		@Override
		public int extract(FluidResource resource, int amount, TransactionContext transaction) {
			ResourceHandler<FluidResource> delegate = delegateSupplier.get();
			return delegate == null ? 0 : delegate.extract(resource, amount, transaction);
		}
	}

	public void refreshContents(ItemStack snapshot) {
		loadPartition(TankItemContents.read(snapshot));
	}

	@Override
	protected UpgradeHandler createUpgradeHandler(int slots, ContainerContents contents, Runnable saveHandler, Runnable invalidateCaches) {
		return super.createUpgradeHandler(slots, contents, this::save, invalidateCaches);
	}

	@Override
	protected void save() {
		if (stack == null || loading || getLinkedStorage().isPresent()) {
			return;
		}
		TankItemContents.write(stack, partitionContents(getTankFluidHandler().getFluidInTank(0),
				IntStream.range(0, getUpgradeHandler().size()).mapToObj(slot -> getUpgradeHandler().getStackInSlot(slot)).toList(), true));
		if (contentsUuid != null) {
			stack.set(ModCoreDataComponents.STORAGE_UUID, contentsUuid);
		}
		onChanged.run();
	}

	@Override
	public ItemStack getWrappedStorageStack() {
		return stack;
	}

	@Override
	protected void onUpgradeRefresh() {
	}

	@Override
	public String getStorageType() {
		return STORAGE_TYPE;
	}

	@Override
	public Component getDisplayName() {
		return stack.getHoverName();
	}
}
