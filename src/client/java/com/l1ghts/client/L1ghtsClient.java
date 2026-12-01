package com.l1ghts.client;

import com.l1ghts.client.capture.ContainerScanner;
import com.l1ghts.client.ui.L1ghtsScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.resources.Identifier;

/** Einstiegspunkt. Oeffnet die UI mit Right Shift (in den Steuerungs-Einstellungen aenderbar). */
public class L1ghtsClient implements ClientModInitializer {
	public static final String MOD_ID = "l1ghts";

	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

	/** Standard: rechte Umschalttaste. */
	public static final KeyMapping OPEN_KEY = KeyMappingHelper.registerKeyMapping(
		new KeyMapping("key.l1ghts.open", InputConstants.Type.KEYBOARD, InputConstants.KEY_RSHIFT, CATEGORY));

	/** Nur in geoeffneten Container-Menues aktiv: schreibt eine Kalibrier-Datei. */
	public static final KeyMapping DUMP_KEY = KeyMappingHelper.registerKeyMapping(
		new KeyMapping("key.l1ghts.dump", InputConstants.Type.KEYBOARD, InputConstants.KEY_F8, CATEGORY));

	private final ContainerScanner scanner = new ContainerScanner();

	@Override
	public void onInitializeClient() {
		L1ghts.init();

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (OPEN_KEY.consumeClick()) {
				if (client.gui.screen() == null && client.player != null) client.gui.setScreen(new L1ghtsScreen());
			}
			try {
				scanner.tick(client);
			} catch (RuntimeException e) {
				L1ghts.LOG.warn("Scan-Fehler: {}", e.toString());
			}
		});

		// F8 (Standard) in einem Container-Menue: Inhalt fuer die Parser-Kalibrierung exportieren.
		ScreenEvents.BEFORE_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			if (!(screen instanceof AbstractContainerScreen<?>)) return;
			ScreenKeyboardEvents.beforeKeyPress(screen).register((s, keyEvent) -> {
				if (DUMP_KEY.matches(keyEvent)) scanner.dump(client, s);
			});
		});

		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> L1ghts.shutdown());
	}
}
