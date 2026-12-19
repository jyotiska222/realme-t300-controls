/**
 * Realme Buds T300 Controller & Monitor GNOME Extension
 * Compatible with GNOME Shell 45+ (including 46, 47, 48)
 *
 * UI modeled directly on the Android companion app's home screen UX:
 * Hero + Aura -> L/R/C Compact Battery Strip -> Noise Control Circles -> Sound Effects -> Other.
 */

import Clutter from 'gi://Clutter';
import Gio from 'gi://Gio';
import GLib from 'gi://GLib';
import GObject from 'gi://GObject';
import St from 'gi://St';

import { Extension, gettext as _ } from 'resource:///org/gnome/shell/extensions/extension.js';
import * as Main from 'resource:///org/gnome/shell/ui/main.js';
import * as PanelMenu from 'resource:///org/gnome/shell/ui/panelMenu.js';
import * as PopupMenu from 'resource:///org/gnome/shell/ui/popupMenu.js';

const ANC_MODES = [
    { id: 'anc', label: 'Noise cancellation', icon: 't300-anc-symbolic.svg' },
    { id: 'normal', label: 'Off', icon: 't300-off-symbolic.svg' },
    { id: 'transparency', label: 'Transparency', icon: 't300-transp-symbolic.svg' }
];

const EQ_PRESETS = [
    { id: 'pure', label: 'Pure Bass' },
    { id: 'bass', label: 'Bass Boost+' },
    { id: 'balanced', label: 'Balanced' },
    { id: 'clear', label: 'Clear Bass' }
];

const EQ_LABEL_MAP = Object.fromEntries(EQ_PRESETS.map(p => [p.id, p.label]));

function getBatteryIcon(level, charging) {
    if (level === undefined || level === null || level < 0) {
        return 'battery-missing-symbolic';
    }
    const rounded = Math.max(0, Math.min(100, Math.round(level / 10) * 10));
    if (charging) {
        return `battery-level-${rounded}-charging-symbolic`;
    }
    return `battery-level-${rounded}-symbolic`;
}

const RealmeT300Indicator = GObject.registerClass(
class RealmeT300Indicator extends PanelMenu.Button {
    _init(extensionPath, settings, openPreferencesFn) {
        super._init(0.0, 'Realme Buds T300 Control');

        this._extensionPath = extensionPath;
        this._settings = settings;
        this._openPreferencesFn = openPreferencesFn;
        this._scriptPath = this._locateControllerScript();
        this._cancellable = new Gio.Cancellable();
        this._timeoutId = null;
        this._ringing = false;
        this._volumeBoost = false;
        this._gameMode = false;
        this._spatialAudio = false;
        this._isConnected = false;
        this._eqExpanded = false;
        this._detailsExpanded = false;
        this._latestData = null;
        this._errorCount = 0;
        this._destroyed = false;
        this._execQueue = Promise.resolve();

        this._interfaceSettings = new Gio.Settings({ schema_id: 'org.gnome.desktop.interface' });

        this._buildPanelWidget();
        this._buildPopupMenu();
        this._applySystemTheme();
        this._setControlsEnabled(false);

        this._accentSignalId = this._interfaceSettings.connect('changed::accent-color', () => {
            this._applySystemTheme();
        });
        this._themeSignalId = this._interfaceSettings.connect('changed::color-scheme', () => {
            this._applySystemTheme();
        });

        this._settingsSignals = [
            this._settings.connect('changed::panel-display-mode', () => this._updatePanelText()),
            this._settings.connect('changed::battery-format', () => this._updatePanelText()),
            this._settings.connect('changed::poll-interval', () => this._resetPollTimer()),
            this._settings.connect('changed::last-case-battery', () => this._refreshStatus())
        ];

        this._initBluez();
        this._refreshStatus();
        this._resetPollTimer();

        this._menuOpenSignalId = this.menu.connect('open-state-changed', (menu, isOpen) => {
            if (isOpen) {
                this._refreshStatus();
            }
        });
    }

    _assetIcon(filename) {
        const path = GLib.build_filenamev([this._extensionPath, 'assets', filename]);
        if (GLib.file_test(path, GLib.FileTest.EXISTS)) {
            return new Gio.FileIcon({ file: Gio.File.new_for_path(path) });
        }
        return null;
    }

    _createIcon(filename, fallbackSymbolic, size, styleClass = null) {
        const gicon = this._assetIcon(filename);
        const params = gicon ? { gicon, icon_size: size } : { icon_name: fallbackSymbolic, icon_size: size };
        if (styleClass) {
            params.style_class = styleClass;
        }
        return new St.Icon(params);
    }

    _locateControllerScript() {
        const candidates = [
            GLib.build_filenamev([this._extensionPath, 'core', 'realme_t300_controller.py']),
            GLib.build_filenamev([this._extensionPath, 'realme_t300_controller.py']),
            GLib.build_filenamev([this._extensionPath, '..', 'core', 'realme_t300_controller.py']),
            GLib.build_filenamev([GLib.get_home_dir(), '.local', 'share', 'gnome-shell', 'extensions', 'realme-t300-control@jyotiska222.github.com', 'core', 'realme_t300_controller.py'])
        ];

        for (const path of candidates) {
            if (GLib.file_test(path, GLib.FileTest.EXISTS)) {
                return path;
            }
        }
        return candidates[0];
    }

    _initBluez() {
        this._bluezProxy = null;
        this._bluezPropChangedId = null;

        try {
            const om = Gio.DBusProxy.new_for_bus_sync(
                Gio.BusType.SYSTEM,
                Gio.DBusProxyFlags.NONE,
                null,
                'org.bluez',
                '/',
                'org.freedesktop.DBus.ObjectManager',
                null
            );

            let devPath = '/org/bluez/hci0/dev_B0_A3_F2_6D_21_DE';
            try {
                const [managed] = om.call_sync('GetManagedObjects', null, Gio.DBusCallFlags.NONE, -1, null).recursiveUnpack();
                for (const [path, ifaces] of Object.entries(managed)) {
                    if (ifaces['org.bluez.Device1']) {
                        const dev = ifaces['org.bluez.Device1'];
                        if ((dev.Name && dev.Name.toLowerCase().includes('realme buds t300')) ||
                            (dev.Alias && dev.Alias.toLowerCase().includes('realme buds t300')) ||
                            dev.Address === 'B0:A3:F2:6D:21:DE') {
                            devPath = path;
                            break;
                        }
                    }
                }
            } catch (_) {}

            this._bluezProxy = Gio.DBusProxy.new_for_bus_sync(
                Gio.BusType.SYSTEM,
                Gio.DBusProxyFlags.NONE,
                null,
                'org.bluez',
                devPath,
                'org.bluez.Device1',
                null
            );

            this._bluezPropChangedId = this._bluezProxy.connect('g-properties-changed', (proxy, changed) => {
                try {
                    const dict = changed.deepUnpack();
                    if ('Connected' in dict) {
                        const isConn = Boolean(dict['Connected']);
                        if (!isConn) {
                            this._applyDisconnected('Headphones disconnected');
                        } else {
                            this._refreshStatus();
                        }
                    }
                } catch (err) {
                    console.error(`[RealmeT300] DBus property changed error: ${err.message}`);
                }
            });
        } catch (e) {
            console.warn(`[RealmeT300] Could not initialize BlueZ DBus proxy: ${e.message}`);
        }
    }

    _isBluezDisconnected() {
        if (!this._bluezProxy) return false;
        try {
            const prop = this._bluezProxy.get_cached_property('Connected');
            if (prop && prop.unpack() === false) return true;
        } catch (_) {}
        return false;
    }

    _applySystemTheme() {
        if (this._destroyed || !this.menu || !this.menu.box) return;

        let accent = 'green';
        try {
            accent = this._interfaceSettings.get_string('accent-color') || 'green';
        } catch (_) {}

        let colorScheme = 'prefer-dark';
        try {
            colorScheme = this._interfaceSettings.get_string('color-scheme') || 'prefer-dark';
        } catch (_) {}

        const isLight = colorScheme === 'default';

        const accents = ['blue', 'teal', 'green', 'yellow', 'orange', 'red', 'pink', 'purple', 'slate'];
        for (const a of accents) {
            this.menu.box.remove_style_class_name(`accent-${a}`);
        }
        this.menu.box.remove_style_class_name('theme-light');
        this.menu.box.remove_style_class_name('theme-dark');

        this.menu.box.add_style_class_name(`accent-${accent}`);
        this.menu.box.add_style_class_name(isLight ? 'theme-light' : 'theme-dark');
    }

    _resetPollTimer() {
        if (this._timeoutId) {
            GLib.source_remove(this._timeoutId);
            this._timeoutId = null;
        }

        const interval = Math.max(3, this._settings.get_int('poll-interval') || 8);
        this._timeoutId = GLib.timeout_add_seconds(GLib.PRIORITY_DEFAULT, interval, () => {
            this._refreshStatus();
            return GLib.SOURCE_CONTINUE;
        });
    }

    _buildPanelWidget() {
        const box = new St.BoxLayout({
            style_class: 't300-panel-box',
            y_align: Clutter.ActorAlign.CENTER
        });

        this._panelIcon = new St.Icon({
            icon_name: 'audio-headphones-symbolic',
            style_class: 'system-status-icon'
        });
        box.add_child(this._panelIcon);

        this._panelLabel = new St.Label({
            text: '',
            y_align: Clutter.ActorAlign.CENTER,
            style_class: 't300-panel-label'
        });
        box.add_child(this._panelLabel);

        this.add_child(box);
    }

    _buildPopupMenu() {
        const containerItem = new PopupMenu.PopupBaseMenuItem({ reactive: false, can_focus: false });
        containerItem.add_style_class_name('t300-flat-item');

        const scroll = new St.ScrollView({
            style_class: 't300-scroll',
            hscrollbar_policy: St.PolicyType.NEVER,
            vscrollbar_policy: St.PolicyType.AUTOMATIC,
            overlay_scrollbars: true,
            x_expand: true
        });

        const root = new St.BoxLayout({
            style_class: 't300-root',
            vertical: true,
            x_expand: true
        });

        // --- 1. Top Bar (Title + Status + Refresh/Prefs) ---
        const topBar = new St.BoxLayout({
            style_class: 't300-topbar',
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        });

        const topTextCol = new St.BoxLayout({
            style_class: 't300-topbar-text',
            vertical: true,
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        });
        topTextCol.add_child(new St.Label({
            text: 'realme Buds T300',
            style_class: 't300-app-title'
        }));
        this._statusLabel = new St.Label({
            text: 'Checking connection...',
            style_class: 't300-app-subtitle'
        });
        topTextCol.add_child(this._statusLabel);
        topBar.add_child(topTextCol);

        const topActions = new St.BoxLayout({
            style_class: 't300-topbar-actions',
            y_align: Clutter.ActorAlign.CENTER
        });

        const refreshBtn = new St.Button({
            style_class: 't300-icon-action',
            can_focus: true,
            reactive: true
        });
        refreshBtn.set_child(new St.Icon({ icon_name: 'view-refresh-symbolic', icon_size: 15 }));
        refreshBtn.connect('clicked', () => {
            this._statusLabel.text = 'Connecting...';
            this._refreshStatus();
        });
        topActions.add_child(refreshBtn);

        const prefsBtn = new St.Button({
            style_class: 't300-icon-action',
            can_focus: true,
            reactive: true
        });
        prefsBtn.set_child(new St.Icon({ icon_name: 'preferences-system-symbolic', icon_size: 15 }));
        prefsBtn.connect('clicked', () => {
            this.menu.close();
            if (this._openPreferencesFn) {
                this._openPreferencesFn();
            }
        });
        topActions.add_child(prefsBtn);

        topBar.add_child(topActions);
        root.add_child(topBar);

        // --- 2. Hero Product Image + Ambient Aura + Compact L/R/C Strip ---
        const heroBlock = new St.BoxLayout({
            style_class: 't300-hero-block',
            vertical: true,
            x_expand: true,
            x_align: Clutter.ActorAlign.CENTER
        });

        this._heroAuraOuter = new St.Bin({
            style_class: 't300-hero-aura-outer',
            x_align: Clutter.ActorAlign.CENTER,
            y_align: Clutter.ActorAlign.CENTER
        });
        this._heroAuraInner = new St.Bin({
            style_class: 't300-hero-aura-inner',
            x_align: Clutter.ActorAlign.CENTER,
            y_align: Clutter.ActorAlign.CENTER
        });
        this._heroImage = this._createIcon('buds-t300.png', 'audio-headphones-symbolic', 92);
        this._heroAuraInner.set_child(this._heroImage);
        this._heroAuraOuter.set_child(this._heroAuraInner);
        heroBlock.add_child(this._heroAuraOuter);

        const batteryStrip = new St.BoxLayout({
            style_class: 't300-battery-strip',
            x_align: Clutter.ActorAlign.CENTER,
            y_align: Clutter.ActorAlign.CENTER
        });

        const leftBadge = this._createBatteryBadge('L', 'battery-level-80-symbolic');
        this._leftBadgeBox = leftBadge.box;
        this._leftIcon = leftBadge.icon;
        this._leftVal = leftBadge.val;
        batteryStrip.add_child(leftBadge.box);

        const rightBadge = this._createBatteryBadge('R', 'battery-level-80-symbolic');
        this._rightBadgeBox = rightBadge.box;
        this._rightIcon = rightBadge.icon;
        this._rightVal = rightBadge.val;
        batteryStrip.add_child(rightBadge.box);

        const caseBadge = this._createBatteryBadge('C', 'battery-level-20-symbolic');
        this._caseBadgeBox = caseBadge.box;
        this._caseIcon = caseBadge.icon;
        this._caseVal = caseBadge.val;
        batteryStrip.add_child(caseBadge.box);

        heroBlock.add_child(batteryStrip);

        this._caseFootnote = new St.Label({
            text: 'Checking earbuds...',
            style_class: 't300-footnote',
            x_align: Clutter.ActorAlign.CENTER
        });
        heroBlock.add_child(this._caseFootnote);
        root.add_child(heroBlock);

        // --- Controls Wrapper (locked & dimmed when disconnected) ---
        this._controlsBox = new St.BoxLayout({
            style_class: 't300-controls-wrap',
            vertical: true,
            x_expand: true
        });

        // --- 3. Noise control Card (3 Circular Icon Buttons) ---
        const noiseCard = new St.BoxLayout({
            style_class: 't300-stock-card',
            vertical: true,
            x_expand: true
        });
        noiseCard.add_child(new St.Label({
            text: 'Noise control',
            style_class: 't300-card-title'
        }));

        const circlesRow = new St.BoxLayout({
            style_class: 't300-anc-circles-row',
            x_expand: true
        });

        this._ancButtons = {};
        this._ancLabels = {};
        for (const mode of ANC_MODES) {
            const col = new St.BoxLayout({
                style_class: 't300-anc-item',
                vertical: true,
                x_expand: true,
                x_align: Clutter.ActorAlign.CENTER
            });

            const circleBtn = new St.Button({
                style_class: 't300-anc-circle-btn',
                can_focus: true,
                reactive: true,
                x_align: Clutter.ActorAlign.CENTER
            });
            circleBtn.set_child(this._createIcon(mode.icon, 'audio-headphones-symbolic', 20));
            circleBtn.connect('clicked', () => this._setNoiseMode(mode.id));

            const lbl = new St.Label({
                text: mode.label,
                style_class: 't300-anc-label',
                x_align: Clutter.ActorAlign.CENTER
            });

            col.add_child(circleBtn);
            col.add_child(lbl);
            circlesRow.add_child(col);

            this._ancButtons[mode.id] = circleBtn;
            this._ancLabels[mode.id] = lbl;
        }
        noiseCard.add_child(circlesRow);
        this._controlsBox.add_child(noiseCard);

        // --- 4. Sound effects Card (EQ mode >, Spatial Audio, Volume enhancer) ---
        const soundCard = new St.BoxLayout({
            style_class: 't300-stock-card',
            vertical: true,
            x_expand: true
        });
        soundCard.add_child(new St.Label({
            text: 'Sound effects',
            style_class: 't300-card-title'
        }));

        // EQ mode > row
        this._eqRowBtn = new St.Button({
            style_class: 't300-row-btn',
            x_expand: true,
            can_focus: true,
            reactive: true
        });
        const eqRowInner = new St.BoxLayout({
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        });
        const eqTextCol = new St.BoxLayout({
            style_class: 't300-row-text-col',
            vertical: true,
            x_expand: true
        });
        eqTextCol.add_child(new St.Label({ text: 'EQ mode', style_class: 't300-row-title' }));
        this._eqValueLabel = new St.Label({ text: 'Clear Bass', style_class: 't300-eq-active-sub' });
        eqTextCol.add_child(this._eqValueLabel);
        eqRowInner.add_child(eqTextCol);

        this._eqChevron = new St.Icon({
            icon_name: 'go-next-symbolic',
            icon_size: 15,
            style_class: 't300-chevron'
        });
        eqRowInner.add_child(this._eqChevron);
        this._eqRowBtn.set_child(eqRowInner);
        this._eqRowBtn.connect('clicked', () => {
            if (!this._isConnected) return;
            this._eqExpanded = !this._eqExpanded;
            this._eqDrawer.visible = this._eqExpanded;
            this._eqChevron.icon_name = this._eqExpanded ? 'pan-down-symbolic' : 'go-next-symbolic';
        });
        soundCard.add_child(this._eqRowBtn);

        // Expandable inline 2x2 EQ preset drawer
        this._eqDrawer = new St.BoxLayout({
            style_class: 't300-eq-drawer',
            vertical: true,
            x_expand: true,
            visible: false
        });
        this._eqButtons = {};
        for (let r = 0; r < EQ_PRESETS.length; r += 2) {
            const row = new St.BoxLayout({ style_class: 't300-eq-drawer-row', x_expand: true });
            for (const preset of EQ_PRESETS.slice(r, r + 2)) {
                const chip = new St.Button({
                    label: preset.label,
                    style_class: 't300-eq-chip',
                    x_expand: true,
                    can_focus: true,
                    reactive: true
                });
                chip.connect('clicked', () => this._setEqPreset(preset.id));
                this._eqButtons[preset.id] = chip;
                row.add_child(chip);
            }
            this._eqDrawer.add_child(row);
        }
        soundCard.add_child(this._eqDrawer);

        soundCard.add_child(this._createDivider());

        // Spatial Audio switch row
        const spatialRow = this._createSwitchRow(
            'Spatial Audio',
            '360° immersive surround sound experience',
            () => {
                if (!this._isConnected) return;
                this._spatialAudio = !this._spatialAudio;
                this._setSwitchChecked(this._spatialSwitch, this._spatialAudio);
                this._runCommand(['--spatial', this._spatialAudio ? 'on' : 'off']);
            }
        );
        this._spatialSwitch = spatialRow.toggleBtn;
        soundCard.add_child(spatialRow.row);

        soundCard.add_child(this._createDivider());

        // Volume enhancer switch row
        const boostRow = this._createSwitchRow(
            'Volume enhancer',
            'Further increase the volume of your audio device',
            () => {
                if (!this._isConnected) return;
                this._volumeBoost = !this._volumeBoost;
                this._setSwitchChecked(this._boostSwitch, this._volumeBoost);
                this._runCommand(['--boost', this._volumeBoost ? 'on' : 'off']);
            }
        );
        this._boostSwitch = boostRow.toggleBtn;
        soundCard.add_child(boostRow.row);

        this._controlsBox.add_child(soundCard);

        // --- 5. Other Card (Game mode, Find earbuds, Device details >) ---
        const otherCard = new St.BoxLayout({
            style_class: 't300-stock-card',
            vertical: true,
            x_expand: true
        });
        otherCard.add_child(new St.Label({
            text: 'Other',
            style_class: 't300-card-title'
        }));

        // Game mode switch row
        const gameRow = this._createSwitchRow(
            'Game mode',
            'Reduced latency for synchronised sound & visuals',
            () => {
                if (!this._isConnected) return;
                this._gameMode = !this._gameMode;
                this._setSwitchChecked(this._gameSwitch, this._gameMode);
                this._runCommand(['--gamemode', this._gameMode ? 'on' : 'off']);
            }
        );
        this._gameSwitch = gameRow.toggleBtn;
        otherCard.add_child(gameRow.row);

        otherCard.add_child(this._createDivider());

        // Find earbuds row with tonal Ring / Stop pill button
        const findRow = new St.BoxLayout({
            style_class: 't300-switch-row',
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        });
        const findTextCol = new St.BoxLayout({
            style_class: 't300-row-text-col',
            vertical: true,
            x_expand: true
        });
        findTextCol.add_child(new St.Label({ text: 'Find earbuds', style_class: 't300-row-title' }));
        this._findSubtitle = new St.Label({
            text: 'Play a chime to locate misplaced earbuds',
            style_class: 't300-row-sub'
        });
        findTextCol.add_child(this._findSubtitle);
        findRow.add_child(findTextCol);

        this._findBtn = new St.Button({
            label: 'Ring',
            style_class: 't300-tonal-btn',
            can_focus: true,
            reactive: true,
            y_align: Clutter.ActorAlign.CENTER
        });
        this._findBtn.connect('clicked', () => {
            if (!this._isConnected) return;
            this._ringing = !this._ringing;
            this._updateFindUI();
            this._runCommand(['--find', this._ringing ? 'on' : 'off']);
        });
        findRow.add_child(this._findBtn);
        otherCard.add_child(findRow);

        otherCard.add_child(this._createDivider());

        // Device details > row (expandable inline)
        this._detailsBtn = new St.Button({
            style_class: 't300-row-btn',
            x_expand: true,
            can_focus: true,
            reactive: true
        });
        const detailsInner = new St.BoxLayout({
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        });
        detailsInner.add_child(new St.Label({
            text: 'Device details',
            style_class: 't300-row-title',
            x_expand: true
        }));
        this._detailsChevron = new St.Icon({
            icon_name: 'go-next-symbolic',
            icon_size: 15,
            style_class: 't300-chevron'
        });
        detailsInner.add_child(this._detailsChevron);
        this._detailsBtn.set_child(detailsInner);
        this._detailsBtn.connect('clicked', () => {
            this._detailsExpanded = !this._detailsExpanded;
            this._detailsDrawer.visible = this._detailsExpanded;
            this._detailsChevron.icon_name = this._detailsExpanded ? 'pan-down-symbolic' : 'go-next-symbolic';
        });
        otherCard.add_child(this._detailsBtn);

        this._detailsDrawer = new St.BoxLayout({
            style_class: 't300-details-drawer',
            vertical: true,
            x_expand: true,
            visible: false
        });
        this._fwLeftVal = this._addDetailLine(this._detailsDrawer, 'Left FW');
        this._fwRightVal = this._addDetailLine(this._detailsDrawer, 'Right FW');
        this._fwCaseVal = this._addDetailLine(this._detailsDrawer, 'Case version');
        this._macVal = this._addDetailLine(this._detailsDrawer, 'MAC');
        this._updatedVal = this._addDetailLine(this._detailsDrawer, 'Last synced');
        otherCard.add_child(this._detailsDrawer);

        this._controlsBox.add_child(otherCard);
        root.add_child(this._controlsBox);

        scroll.add_child(root);
        containerItem.add_child(scroll);
        this.menu.addMenuItem(containerItem);
    }

    _createBatteryBadge(tag, defaultIcon) {
        const box = new St.BoxLayout({
            style_class: 't300-bat-badge',
            vertical: true,
            x_align: Clutter.ActorAlign.CENTER
        });

        const tagCircle = new St.Bin({
            style_class: 't300-bat-circle-tag',
            x_align: Clutter.ActorAlign.CENTER,
            y_align: Clutter.ActorAlign.CENTER
        });
        tagCircle.set_child(new St.Label({ text: tag }));
        box.add_child(tagCircle);

        const pctRow = new St.BoxLayout({
            style_class: 't300-bat-pct-row',
            x_align: Clutter.ActorAlign.CENTER,
            y_align: Clutter.ActorAlign.CENTER
        });
        const icon = new St.Icon({ icon_name: defaultIcon, icon_size: 14 });
        const val = new St.Label({ text: '--%', style_class: 't300-bat-pct-val' });
        pctRow.add_child(icon);
        pctRow.add_child(val);
        box.add_child(pctRow);

        return { box, icon, val };
    }

    _createDivider() {
        return new St.Widget({
            style_class: 't300-divider',
            x_expand: true
        });
    }

    _createSwitchRow(title, subtitle, onToggle) {
        const row = new St.BoxLayout({
            style_class: 't300-switch-row',
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        });

        const textCol = new St.BoxLayout({
            style_class: 't300-row-text-col',
            vertical: true,
            x_expand: true
        });
        textCol.add_child(new St.Label({ text: title, style_class: 't300-row-title' }));
        const subLbl = new St.Label({ text: subtitle, style_class: 't300-row-sub' });
        subLbl.clutter_text.line_wrap = true;
        textCol.add_child(subLbl);
        row.add_child(textCol);

        const toggleBtn = new St.Button({
            style_class: 't300-switch',
            can_focus: true,
            reactive: true,
            y_align: Clutter.ActorAlign.CENTER
        });
        const knob = new St.Widget({
            style_class: 't300-switch-knob',
            x_align: Clutter.ActorAlign.START,
            y_align: Clutter.ActorAlign.CENTER
        });
        const trackBin = new St.Bin({
            x_expand: true,
            y_expand: true,
            x_align: Clutter.ActorAlign.START,
            y_align: Clutter.ActorAlign.CENTER
        });
        trackBin.set_child(knob);
        toggleBtn.set_child(trackBin);
        toggleBtn._trackBin = trackBin;
        toggleBtn.connect('clicked', onToggle);

        row.add_child(toggleBtn);
        return { row, toggleBtn };
    }

    _setSwitchChecked(btn, checked) {
        if (checked) {
            btn.add_style_class_name('checked');
            btn._trackBin.x_align = Clutter.ActorAlign.END;
        } else {
            btn.remove_style_class_name('checked');
            btn._trackBin.x_align = Clutter.ActorAlign.START;
        }
    }

    _addDetailLine(parent, key) {
        const row = new St.BoxLayout({ style_class: 't300-detail-row', x_expand: true });
        row.add_child(new St.Label({ text: key, style_class: 't300-detail-key', x_expand: true }));
        const val = new St.Label({ text: '--', style_class: 't300-detail-val' });
        row.add_child(val);
        parent.add_child(row);
        return val;
    }

    _updateFindUI() {
        if (this._ringing && this._isConnected) {
            this._findBtn.add_style_class_name('ringing');
            this._findBtn.label = 'Stop';
            this._findSubtitle.text = 'Ringing earbuds...';
        } else {
            this._findBtn.remove_style_class_name('ringing');
            this._findBtn.label = 'Ring';
            this._findSubtitle.text = 'Play a chime to locate misplaced earbuds';
        }
    }

    _setControlsEnabled(enabled) {
        this._isConnected = enabled;
        if (!this._controlsBox) return;

        if (enabled) {
            this._controlsBox.remove_style_class_name('t300-controls-disabled');
            this._heroAuraOuter.add_style_class_name('online');
            this._heroAuraInner.add_style_class_name('online');
            this._heroImage.remove_style_class_name('t300-hero-offline');
        } else {
            this._controlsBox.add_style_class_name('t300-controls-disabled');
            this._heroAuraOuter.remove_style_class_name('online');
            this._heroAuraInner.remove_style_class_name('online');
            this._heroImage.add_style_class_name('t300-hero-offline');
        }

        const interactive = [
            ...Object.values(this._ancButtons),
            ...Object.values(this._eqButtons),
            this._eqRowBtn,
            this._spatialSwitch,
            this._boostSwitch,
            this._gameSwitch,
            this._findBtn
        ];

        for (const btn of interactive) {
            if (btn) {
                btn.reactive = enabled;
                btn.can_focus = enabled;
            }
        }
    }

    async _execPython(args) {
        this._execQueue = this._execQueue.then(
            () => this._execPythonInternal(args),
            () => this._execPythonInternal(args)
        );
        return this._execQueue;
    }

    async _execPythonInternal(args) {
        return new Promise((resolve, reject) => {
            try {
                const subCancellable = new Gio.Cancellable();
                const proc = Gio.Subprocess.new(
                    ['python3', this._scriptPath, ...args, '--json'],
                    Gio.SubprocessFlags.STDOUT_PIPE | Gio.SubprocessFlags.STDERR_PIPE
                );

                const timeoutSource = GLib.timeout_add(GLib.PRIORITY_DEFAULT, 2500, () => {
                    subCancellable.cancel();
                    try {
                        proc.force_exit();
                    } catch (_) {}
                    return GLib.SOURCE_REMOVE;
                });

                proc.communicate_utf8_async(null, subCancellable, (proc, res) => {
                    GLib.source_remove(timeoutSource);
                    try {
                        const [, stdout, stderr] = proc.communicate_utf8_finish(res);
                        if (stdout && stdout.trim().length > 0) {
                            const data = JSON.parse(stdout.trim());
                            resolve(data);
                        } else {
                            reject(new Error(stderr || 'Empty response from python script'));
                        }
                    } catch (e) {
                        reject(e);
                    }
                });
            } catch (e) {
                reject(e);
            }
        });
    }

    async _refreshStatus() {
        if (this._destroyed) return;

        if (this._isBluezDisconnected()) {
            this._applyDisconnected('Headphones disconnected');
            return;
        }

        try {
            const data = await this._execPython([]);
            if (!data || !data.connected) {
                this._applyDisconnected(data ? data.error : 'Not connected');
            } else {
                this._errorCount = 0;
                this._latestData = data;
                this._applyStatus(data);
            }
        } catch (e) {
            this._errorCount++;
            if (this._errorCount >= 2) {
                this._applyDisconnected(e.message);
            }
        }
    }

    async _setNoiseMode(mode) {
        if (!this._isConnected || this._isBluezDisconnected()) return;
        this._updateNoiseModeUI(mode);
        try {
            const data = await this._execPython(['--anc', mode]);
            if (data && data.connected) {
                this._errorCount = 0;
                this._latestData = data;
                this._applyStatus(data);
            }
        } catch (e) {
            console.error(`[RealmeT300] Error setting ANC mode: ${e.message}`);
        }
    }

    async _setEqPreset(preset) {
        if (!this._isConnected || this._isBluezDisconnected()) return;
        this._updateEqUI(preset);
        try {
            const data = await this._execPython(['--eq', preset]);
            if (data && data.connected) {
                this._errorCount = 0;
                this._latestData = data;
                this._applyStatus(data);
            }
        } catch (e) {
            console.error(`[RealmeT300] Error setting EQ preset: ${e.message}`);
        }
    }

    async _runCommand(cmdArgs) {
        if (!this._isConnected || this._isBluezDisconnected()) return;
        try {
            const data = await this._execPython(cmdArgs);
            if (data && data.connected) {
                this._errorCount = 0;
                this._latestData = data;
                this._applyStatus(data);
            }
        } catch (e) {
            console.error(`[RealmeT300] Command error: ${e.message}`);
        }
    }

    _applyStatus(data) {
        if (this._destroyed) return;

        if (!data || !data.connected) {
            this._applyDisconnected(data ? data.error : 'Not connected');
            return;
        }

        this._errorCount = 0;
        this._setControlsEnabled(true);

        this._statusLabel.add_style_class_name('online');
        this._statusLabel.text = 'Connected';

        // Compact L/R/C Battery Strip
        const bat = data.battery || {};
        const left = bat.left || {};
        const right = bat.right || {};
        const caseData = bat.case || {};

        const leftLvl = left.level ?? null;
        const rightLvl = right.level ?? null;
        this._leftVal.text = leftLvl !== null ? `${leftLvl}%` : '--%';
        this._rightVal.text = rightLvl !== null ? `${rightLvl}%` : '--%';
        this._leftIcon.icon_name = getBatteryIcon(left.level, left.charging);
        this._rightIcon.icon_name = getBatteryIcon(right.level, right.charging);

        this._leftBadgeBox.remove_style_class_name('t300-bat-badge-dim');
        this._rightBadgeBox.remove_style_class_name('t300-bat-badge-dim');
        this._updateLowClass(this._leftVal, leftLvl, left.charging);
        this._updateLowClass(this._rightVal, rightLvl, right.charging);

        const isCaseLive = Boolean(caseData.is_live);
        if (isCaseLive) {
            const cLvl = caseData.level ?? 0;
            this._caseVal.text = `${cLvl}%`;
            this._caseIcon.icon_name = getBatteryIcon(cLvl, caseData.charging);
            this._caseBadgeBox.remove_style_class_name('t300-bat-badge-dim');
            this._updateLowClass(this._caseVal, cLvl, caseData.charging);
            this._caseFootnote.text = 'Case battery live (lid open)';
        } else {
            const lastLvl = caseData.last_known_level ?? 20;
            this._caseVal.text = `${lastLvl}%`;
            this._caseIcon.icon_name = getBatteryIcon(lastLvl, caseData.last_known_charging);
            this._caseBadgeBox.add_style_class_name('t300-bat-badge-dim');
            this._updateLowClass(this._caseVal, lastLvl, caseData.last_known_charging);

            if (caseData.last_known_time) {
                const parts = caseData.last_known_time.split(' ');
                const timeStr = parts.length > 1 ? parts[1].slice(0, 5) : caseData.last_known_time;
                this._caseFootnote.text = `Case battery cached · Last seen ${timeStr}`;
            } else {
                this._caseFootnote.text = 'Case battery cached (lid closed)';
            }
        }

        this._updatePanelText();

        if (data.noise_control && data.noise_control.mode) {
            this._updateNoiseModeUI(data.noise_control.mode);
        }

        const eqId = data.sound_effect && data.sound_effect.preset;
        if (eqId) {
            this._updateEqUI(eqId);
        }

        if (data.game_mode !== undefined && data.game_mode !== null) {
            this._gameMode = Boolean(data.game_mode);
            this._setSwitchChecked(this._gameSwitch, this._gameMode);
        }
        if (data.spatial_audio !== undefined && data.spatial_audio !== null) {
            this._spatialAudio = Boolean(data.spatial_audio);
            this._setSwitchChecked(this._spatialSwitch, this._spatialAudio);
        }
        this._setSwitchChecked(this._boostSwitch, this._volumeBoost);
        this._updateFindUI();

        const fw = data.firmware || {};
        this._fwLeftVal.text = fw.left_fw || '--';
        this._fwRightVal.text = fw.right_fw || '--';
        this._fwCaseVal.text = fw.case_fw || '--';
        this._macVal.text = data.mac || '--';
        this._updatedVal.text = data.updated_at || 'Just now';
    }

    _updateLowClass(label, level, charging) {
        if (level !== null && level <= 15 && !charging) {
            label.add_style_class_name('t300-bat-low');
        } else {
            label.remove_style_class_name('t300-bat-low');
        }
    }

    _updatePanelText() {
        if (this._destroyed) return;

        const displayMode = this._settings.get_string('panel-display-mode') || 'icon-and-battery';
        const batteryFormat = this._settings.get_string('battery-format') || 'compact';

        if (displayMode === 'icon-only') {
            this._panelIcon.show();
            this._panelLabel.hide();
            return;
        }

        if (displayMode === 'battery-only') {
            this._panelIcon.hide();
        } else {
            this._panelIcon.show();
        }

        if (!this._latestData || !this._latestData.connected) {
            this._panelLabel.hide();
            this._panelIcon.opacity = 135;
            return;
        }

        this._panelIcon.opacity = 255;

        const bat = this._latestData.battery || {};
        const left = bat.left || {};
        const right = bat.right || {};
        const caseData = bat.case || {};

        const lLvl = left.level ?? '--';
        const rLvl = right.level ?? '--';
        const isCaseLive = caseData.is_live;
        const cLvl = isCaseLive ? (caseData.level ?? '--') : (caseData.last_known_level ?? 20);

        if (batteryFormat === 'buds-only') {
            this._panelLabel.text = `${lLvl}% · ${rLvl}%`;
        } else if (batteryFormat === 'labeled') {
            this._panelLabel.text = `L: ${lLvl}% R: ${rLvl}% C: ${cLvl}%`;
        } else {
            this._panelLabel.text = `${lLvl}% · ${rLvl}% · ${cLvl}%`;
        }

        this._panelLabel.show();
    }

    _updateNoiseModeUI(activeMode) {
        for (const [modeId, btn] of Object.entries(this._ancButtons)) {
            const lbl = this._ancLabels[modeId];
            if (modeId === activeMode && this._isConnected) {
                btn.add_style_class_name('active');
                lbl?.add_style_class_name('active');
            } else {
                btn.remove_style_class_name('active');
                lbl?.remove_style_class_name('active');
            }
        }
    }

    _updateEqUI(activePreset) {
        this._eqValueLabel.text = EQ_LABEL_MAP[activePreset] || activePreset || 'Clear Bass';
        for (const [presetId, chip] of Object.entries(this._eqButtons)) {
            if (presetId === activePreset && this._isConnected) {
                chip.add_style_class_name('active');
            } else {
                chip.remove_style_class_name('active');
            }
        }
    }

    _applyDisconnected(reason) {
        if (this._destroyed) return;

        this._latestData = null;
        this._ringing = false;
        this._eqExpanded = false;
        this._eqDrawer.visible = false;
        this._eqChevron.icon_name = 'go-next-symbolic';
        this._setControlsEnabled(false);

        this._statusLabel.remove_style_class_name('online');
        this._statusLabel.text = 'Disconnected';

        this._panelLabel.hide();
        this._panelIcon.opacity = 135;

        this._leftVal.text = '--%';
        this._rightVal.text = '--%';
        this._caseVal.text = '--%';
        this._leftBadgeBox.add_style_class_name('t300-bat-badge-dim');
        this._rightBadgeBox.add_style_class_name('t300-bat-badge-dim');
        this._caseBadgeBox.add_style_class_name('t300-bat-badge-dim');
        this._leftIcon.icon_name = 'battery-missing-symbolic';
        this._rightIcon.icon_name = 'battery-missing-symbolic';
        this._caseIcon.icon_name = 'battery-missing-symbolic';
        this._caseFootnote.text = reason ? `${reason} · Controls disabled` : 'Connect earbuds to unlock controls';

        this._updateNoiseModeUI(null);
        this._updateEqUI(null);
        this._setSwitchChecked(this._spatialSwitch, false);
        this._setSwitchChecked(this._boostSwitch, false);
        this._setSwitchChecked(this._gameSwitch, false);
        this._updateFindUI();
    }

    destroy() {
        this._destroyed = true;
        if (this._timeoutId) {
            GLib.source_remove(this._timeoutId);
            this._timeoutId = null;
        }
        if (this._cancellable) {
            this._cancellable.cancel();
            this._cancellable = null;
        }

        if (this._interfaceSettings) {
            if (this._accentSignalId) {
                this._interfaceSettings.disconnect(this._accentSignalId);
                this._accentSignalId = null;
            }
            if (this._themeSignalId) {
                this._interfaceSettings.disconnect(this._themeSignalId);
                this._themeSignalId = null;
            }
            this._interfaceSettings = null;
        }

        if (this._settingsSignals && this._settings) {
            for (const sig of this._settingsSignals) {
                this._settings.disconnect(sig);
            }
            this._settingsSignals = [];
        }

        if (this._menuOpenSignalId) {
            this.menu.disconnect(this._menuOpenSignalId);
            this._menuOpenSignalId = null;
        }

        if (this._bluezProxy) {
            if (this._bluezPropChangedId) {
                this._bluezProxy.disconnect(this._bluezPropChangedId);
                this._bluezPropChangedId = null;
            }
            this._bluezProxy = null;
        }

        super.destroy();
    }
});

export default class RealmeT300Extension extends Extension {
    enable() {
        this._settings = this.getSettings();
        this._loadIndicator();

        this._posSignals = [
            this._settings.connect('changed::panel-position', () => this._loadIndicator()),
            this._settings.connect('changed::panel-index', () => this._loadIndicator())
        ];
    }

    _loadIndicator() {
        this._removeIndicator();

        this._indicator = new RealmeT300Indicator(
            this.path,
            this._settings,
            () => this.openPreferences()
        );

        const position = this._settings.get_string('panel-position') || 'right';
        const index = this._settings.get_int('panel-index') || 0;

        Main.panel.addToStatusArea(this.uuid, this._indicator, index, position);
    }

    _removeIndicator() {
        if (this._indicator) {
            this._indicator.destroy();
            this._indicator = null;
        }
    }

    disable() {
        if (this._posSignals && this._settings) {
            for (const sig of this._posSignals) {
                this._settings.disconnect(sig);
            }
            this._posSignals = [];
        }

        this._removeIndicator();
        this._settings = null;
    }
}
