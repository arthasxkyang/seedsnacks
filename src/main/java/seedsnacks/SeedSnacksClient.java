package seedsnacks;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@Mod(value = SeedSnacks.ID, dist = Dist.CLIENT)
public final class SeedSnacksClient {
    public SeedSnacksClient(IEventBus bus) {
        bus.addListener((RegisterMenuScreensEvent event) ->
                event.register(SeedSnacks.MACHINE_MENU.get(), PopcornMachineScreen::new));
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerBlockEntityRenderer(SeedSnacks.MACHINE_ENTITY.get(), context -> new PopcornRenderer()));
    }
}
