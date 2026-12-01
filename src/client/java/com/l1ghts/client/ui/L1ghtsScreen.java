package com.l1ghts.client.ui;

import com.l1ghts.client.L1ghts;
import com.l1ghts.client.L1ghtsClient;
import com.l1ghts.client.ui.panels.AiPanel;
import com.l1ghts.client.ui.panels.AuctionPanel;
import com.l1ghts.client.ui.panels.CraftingPanel;
import com.l1ghts.client.ui.panels.DashboardPanel;
import com.l1ghts.client.ui.panels.HistoryPanel;
import com.l1ghts.client.ui.panels.InvestmentsPanel;
import com.l1ghts.client.ui.panels.MetaPanel;
import com.l1ghts.client.ui.panels.SettingsPanel;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Hauptfenster des L1ghts Client: macOS-inspiriertes Fenster in Schwarz/Lila mit Seitenleiste. */
public class L1ghtsScreen extends Screen {
	private static int lastTab = 0;

	private final Ui ui = new Ui();
	private final List<Panel> panels = new ArrayList<>();
	private int active;
	private EditBox input;
	private boolean inputWanted;
	private int ix, iy, iw, ih;
	private String hint = "";

	public L1ghtsScreen() {
		super(Component.literal("L1ghts Client"));
		panels.add(new DashboardPanel(this));
		panels.add(new AuctionPanel(this));
		panels.add(new CraftingPanel(this));
		panels.add(new InvestmentsPanel(this));
		panels.add(new MetaPanel(this));
		panels.add(new HistoryPanel(this));
		panels.add(new AiPanel(this));
		panels.add(new SettingsPanel(this));
		active = Math.min(lastTab, panels.size() - 1);
	}

	@Override
	protected void init() {
		input = new EditBox(this.font, 0, 0, 100, 14, Component.empty());
		input.setBordered(false);
		input.setMaxLength(600);
		input.setResponder(s -> panels.get(active).onInput(s));
		input.visible = false;
		this.addWidget(input);
		panels.get(active).onShow();
	}

	// ---------------------------------------------------------------- API fuer Panels

	/** Fordert fuer diesen Frame das gemeinsame Eingabefeld an dieser Stelle an. */
	public void input(int x, int y, int w, int h, String hintText) {
		inputWanted = true;
		ix = x;
		iy = y;
		iw = w;
		ih = h;
		hint = hintText;
	}

	public void setInput(String text) {
		if (input != null) input.setValue(text);
	}

	public String inputText() {
		return input == null ? "" : input.getValue();
	}

	public void focusInput() {
		if (input != null) {
			input.visible = true;
			this.setFocused(input);
			input.setFocused(true);
		}
	}

	public void selectTab(int i) {
		if (i < 0 || i >= panels.size()) return;
		active = i;
		lastTab = i;
		input.setValue("");
		input.setFocused(false);
		panels.get(i).onShow();
	}

	/** Oeffnet einen Reiter und uebergibt ein Item. */
	public void openItem(int tab, String itemId) {
		selectTab(tab);
		panels.get(tab).selectItem(itemId);
	}

	public static final int TAB_INVESTMENTS = 3;
	public static final int TAB_META = 4;
	public static final int TAB_HISTORY = 5;
	public static final int TAB_SETTINGS = 7;

	private static final Icons.Icon[] NAV_ICONS = {Icons.DASHBOARD, Icons.GAVEL, Icons.HAMMER, Icons.BARS, Icons.SEARCH, Icons.CLOCK, Icons.SPARKLE, Icons.GEAR};
	private static boolean calcOpen = true;

	/** Laedt den aktiven Reiter neu (Refresh-Knopf). */
	public void reloadActive() {
		L1ghts.service.requestRefresh();
		panels.get(active).refreshView();
	}

	// ---------------------------------------------------------------- Rendering

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		ui.begin(graphics, this.font, mouseX, mouseY);
		ui.vgrad(0, 0, this.width, this.height, 0xD0140A2A, 0xD00A0614);

		int winW = Math.min(this.width - 16, 1000), winH = Math.min(this.height - 16, 560);
		int wx = (this.width - winW) / 2, wy = (this.height - winH) / 2;
		ui.rrect(wx - 2, wy - 2, winW + 4, winH + 4, 8, 0x60401C80);
		ui.rrect(wx - 1, wy - 1, winW + 2, winH + 2, 7, Theme.WIN_BORDER);
		ui.rrect(wx, wy, winW, winH, 6, Theme.WINDOW);
		ui.vgrad(wx + 1, wy + 6, winW - 2, 60, Theme.WINDOW_TOP, Theme.WINDOW);

		// Titelleiste: Ampel-Punkte | Logo + Titel | Status + Refresh
		int tb = 24;
		ui.hgrad(wx + 3, wy + 1, winW - 6, tb - 1, Theme.TITLEBAR, Theme.WINDOW_TOP);
		ui.rect(wx + 3, wy + tb, winW - 6, 1, Theme.BORDER);
		dot(wx + 10, wy + 8, Theme.DOT_RED, this::onClose);
		dot(wx + 24, wy + 8, Theme.DOT_YELLOW, () -> {});
		dot(wx + 38, wy + 8, Theme.DOT_GREEN, () -> {});
		ui.rect(wx + 56, wy + 1, 1, tb - 1, Theme.BORDER);
		ui.icon(Icons.SPARKLE, wx + 64, wy + 6, Theme.ACCENT_HI);
		ui.title("L1ghts Client", wx + 80, wy + 8, Theme.TEXT);

		long last = L1ghts.service.lastRefresh();
		boolean fresh = last != 0;
		int rbx = wx + winW - 24;
		boolean rhv = ui.hover(rbx, wy + 4, 16, 16);
		ui.circle(rbx, wy + 4, 16, rhv ? Theme.ACCENT_DIM : 0xFF2A1B52);
		ui.icon(Icons.REFRESH, rbx + 2, wy + 7, Theme.ACCENT_HI);
		ui.hit(rbx, wy + 4, 16, 16, this::reloadActive);
		String status = fresh ? ageText(last) : "Keine Daten";
		int sx = rbx - 10 - ui.tw(status);
		ui.text(status, sx, wy + 8, Theme.MUTED);
		ui.circle(sx - 10, wy + 9, 6, fresh ? Theme.ONLINE : Theme.AMBER);

		// Seitenleiste
		int sw = 118;
		ui.rect(wx + 1, wy + tb + 1, sw, winH - tb - 2, Theme.SIDEBAR);
		ui.rect(wx + 1 + sw, wy + tb + 1, 1, winH - tb - 2, Theme.BORDER);
		int items = panels.size() + 1;
		int itemH = Math.max(16, Math.min(22, (winH - tb - 56) / items));
		int ty = wy + tb + 8;
		for (int i = 0; i < items; i++) {
			final int idx = i;
			boolean isCalc = i == panels.size();
			boolean act = isCalc ? calcOpen : i == active;
			int nx = wx + 8, nw = sw - 14, nh = itemH - 2;
			boolean hv = ui.hover(nx, ty, nw, nh);
			if (act && !isCalc) {
				ui.rrect(nx, ty, nw, nh, 5, 0xFF7B52D8);
				ui.rrect(nx + 1, ty + 1, nw - 2, nh - 2, 4, Theme.NAV_RIGHT);
				ui.hgrad(nx + 3, ty + 1, nw - 6, nh - 2, Theme.NAV_LEFT, Theme.NAV_RIGHT);
			} else if (hv) {
				ui.rrect(nx, ty, nw, nh, 5, Theme.SURFACE2);
			}
			Icons.Icon ic = isCalc ? Icons.CALC : NAV_ICONS[Math.min(i, NAV_ICONS.length - 1)];
			ui.icon(ic, nx + 7, ty + (nh - 11) / 2, act ? 0xFFFFFFFF : Theme.ACCENT_HI);
			String label = isCalc ? "Calculator" : panels.get(i).name();
			ui.text(label, nx + 24, ty + (nh - ui.lh()) / 2 + 1, act && !isCalc ? 0xFFFFFFFF : act ? Theme.TEXT : Theme.MUTED);
			ui.hit(nx, ty, nw, nh, () -> {
				if (idx == panels.size()) calcOpen = !calcOpen;
				else selectTab(idx);
			});
			ty += itemH;
		}
		// Fusszeile: Logo
		int fy = wy + winH - 30;
		ui.rect(wx + 10, fy - 4, sw - 18, 1, Theme.BORDER);
		Icons.pulse(ui, wx + 14, fy + 2, Theme.ACCENT);
		ui.title("L1ghts", wx + 36, fy + 2, Theme.TEXT);
		ui.text("Market Intelligence", wx + 36, fy + 13, Theme.FAINT);

		// Inhalt (+ Rechner-Spalte, sofern Platz ist; sonst schwebend)
		int cx = wx + sw + 14, cy = wy + tb + 10, cw = winW - sw - 24, ch = winH - tb - 18;
		boolean reserve = calcOpen && cw - CalcWidget.WIDTH - 10 >= 400;
		int contentW = reserve ? cw - CalcWidget.WIDTH - 10 : cw;
		inputWanted = false;
		panels.get(active).render(ui, cx, cy, contentW, ch);
		renderInput();
		if (calcOpen) {
			int calcX = reserve ? cx + contentW + 10 : wx + winW - CalcWidget.WIDTH - 10;
			int calcY = reserve ? cy : wy + winH - CalcWidget.height() - 10;
			if (!reserve) ui.hit(calcX, calcY, CalcWidget.WIDTH, CalcWidget.height(), () -> {});
			CalcWidget.render(ui, calcX, calcY, () -> CalcWidget.minimized = !CalcWidget.minimized);
		}
	}

	private static String ageText(long ts) {
		long s = Math.max(0, (System.currentTimeMillis() - ts) / 1000);
		return "Aktualisiert " + (s < 90 ? "vor " + s + " s" : "vor " + (s / 60) + " min");
	}

	private void dot(int x, int y, int color, Runnable r) {
		boolean hv = ui.hover(x - 2, y - 2, 12, 12);
		ui.circle(x, y, 8, hv ? color : Theme.withAlpha(color, 0xE0));
		ui.hit(x - 2, y - 2, 12, 12, r);
	}

	private void renderInput() {
		if (!inputWanted) {
			if (input.visible) {
				input.visible = false;
				input.setFocused(false);
			}
			return;
		}
		boolean focused = input.isFocused();
		ui.rrect(ix, iy, iw, ih, 5, focused ? Theme.ACCENT_HI : Theme.BORDER);
		ui.rrect(ix + 1, iy + 1, iw - 2, ih - 2, 4, Theme.CALC_DISPLAY);
		input.visible = true;
		input.setPosition(ix + 7, iy + (ih - 8) / 2);
		input.setWidth(iw - 14);
		if (input.getValue().isEmpty() && !focused) ui.text(ui.fit(hint, iw - 14), ix + 7, iy + (ih - 8) / 2, Theme.FAINT);
		ui.hit(ix, iy, iw, ih, this::focusInput);
		input.extractRenderState(ui.g, ui.mx, ui.my, 0f);
	}

	// ---------------------------------------------------------------- Eingabe

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		boolean widget = super.mouseClicked(event, doubleClick);
		// Position aus dem letzten Frame (vom Spiel gelieferte GUI-Koordinaten) statt aus dem Event:
		// unabhaengig davon, in welchem Koordinatenraum das Event rechnet. Jede Maustaste zaehlt als Klick
		// (SDL und GLFW nummerieren die Tasten unterschiedlich).
		boolean hit = ui.click(ui.mx, ui.my);
		L1ghts.LOG.info("Klick bei {}/{} (Event {}/{}), Treffer: {}", ui.mx, ui.my, (int) event.x(), (int) event.y(), hit);
		return hit || widget;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (panels.get(active).scroll(mouseX, mouseY, scrollY)) return true;
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		boolean typing = input != null && input.visible && input.isFocused();
		if (!typing && L1ghtsClient.OPEN_KEY.matches(event)) {
			this.onClose();
			return true;
		}
		if (typing && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			panels.get(active).onEnter();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(null);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
