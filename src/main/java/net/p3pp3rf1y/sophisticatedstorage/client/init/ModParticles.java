package net.p3pp3rf1y.sophisticatedstorage.client.init;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.registries.DependentDeferredRegister;
import net.p3pp3rf1y.sophisticatedstorage.SophisticatedStorage;
import net.p3pp3rf1y.sophisticatedstorage.client.particle.CustomTintTerrainParticle;

public class ModParticles {
	private ModParticles() {
	}

	public static void registerProviders(IEventBus modBus) {
		DependentDeferredRegister.ParticleProviders particles = DependentDeferredRegister.createParticleProviders(SophisticatedStorage.MOD_ID);
		particles.registerSpriteRegistration(net.p3pp3rf1y.sophisticatedstorage.init.ModParticles.TERRAIN_PARTICLE,
				spriteSet -> new CustomTintTerrainParticle.Factory());
		particles.register(modBus);
	}
}
