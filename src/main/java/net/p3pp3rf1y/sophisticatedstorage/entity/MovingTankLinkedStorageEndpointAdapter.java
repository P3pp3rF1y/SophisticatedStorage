package net.p3pp3rf1y.sophisticatedstorage.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageBlockEndpoint;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageEndpointAdapter;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageHostDescriptor;
import net.p3pp3rf1y.sophisticatedstorage.block.TankItemLinkedStorageEndpointAdapter;

import java.util.function.BiConsumer;
import java.util.function.Function;

public final class MovingTankLinkedStorageEndpointAdapter implements ILinkedStorageEndpointAdapter<ILinkedStorageBlockEndpoint> {
	private final TankItemLinkedStorageEndpointAdapter delegate = new TankItemLinkedStorageEndpointAdapter();
	private final Function<ILinkedStorageBlockEndpoint, ItemStack> getStack;
	private final BiConsumer<ILinkedStorageBlockEndpoint, ItemStack> setStack;

	public MovingTankLinkedStorageEndpointAdapter(Function<ILinkedStorageBlockEndpoint, ItemStack> getStack,
			BiConsumer<ILinkedStorageBlockEndpoint, ItemStack> setStack) {
		this.getStack = getStack;
		this.setStack = setStack;
	}

	@Override
	public ResourceLocation factoryId() {
		return delegate.factoryId();
	}

	@Override
	public Compatibility getCompatibility(ServerLevel level, ILinkedStorageBlockEndpoint endpoint, LinkedStorageHostDescriptor descriptor) {
		return endpoint.isLinkedStorageLinkCandidate() ? delegate.getCompatibility(level, getStack.apply(endpoint), descriptor) : Compatibility.INCOMPATIBLE;
	}

	@Override
	public LinkedStorageHostDescriptor createHostDescriptor(ServerLevel level, ILinkedStorageBlockEndpoint endpoint) {
		return delegate.createHostDescriptor(level, getStack.apply(endpoint));
	}

	@Override
	public CompoundTag copyCanonicalContents(ServerLevel level, ILinkedStorageBlockEndpoint endpoint) {
		return delegate.copyCanonicalContents(level, getStack.apply(endpoint));
	}

	@Override
	public void bindEndpoint(ServerLevel level, ILinkedStorageBlockEndpoint endpoint, LinkedStorageEndpointData data) {
		ItemStack stack = getStack.apply(endpoint).copy();
		delegate.bindEndpoint(level, stack, data);
		setStack.accept(endpoint, stack);
	}
}
