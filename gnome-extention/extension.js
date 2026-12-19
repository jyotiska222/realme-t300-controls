/**
 * Realme Buds T300 Controller & Monitor GNOME Extension
 * Compatible with GNOME Shell 45+ (including 46, 47, 48)
 *
 * Reverse-engineered Bluetooth controller for Realme Buds T300 earbuds.
 * Modern GNOME 48 Quick Settings / Libadwaita design with dynamic accent sync.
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
    { id: 'anc', label: 'ANC', icon: 't300-anc-symbolic.svg' },
    { id: 'normal', label: 'Off', icon: 't300-off-symbolic.svg' },
    { id: 'transparency', label: 'Transparency', icon: 't300-transp-symbolic.svg' }
];

const EQ_PRESETS = [
    { id: 'pure', label: 'Pure Bass', subtitle: 'Deep sub-bass' },
    { id: 'bass', label: 'Bass Boost+', subtitle: 'Warm punch' },
    { id: 'balanced', label: 'Balanced', subtitle: 'Natural studio' },
    { id: 'clear', label: 'Clear', subtitle: 'Crisp vocals' }
];

const EQ_LABEL_MAP = Object.fromEntries(EQ_PRESETS.map(p => [p.id, p.label]));
const TRACK_WIDTH_PX = 82;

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
        this._syncingToggles = false;
        this._ringing = false;
        this._volumeBoost = false;
        this._gameMode = false;
        this._spatialAudio = false;
        this._isConnected = false;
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

    _createIcon(filename, fallbackSymbolic, size) {
        const gicon = this._assetIcon(filename);
        if (gicon) {
            return new St.Icon({ gicon, icon_size: size });
        }
        return new St.Icon({ icon_name: fallbackSymbolic, icon_size: size });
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
        if (!this._bluezProxy) {
            return false;
        }
        try {
            const prop = this._bluezProxy.get_cached_property('Connected');
            if (prop && prop.unpack() === false) {
                return true;
            }
        } catch (_) {}
        return false;
    }

    _applySystemTheme() {
        if (this._destroyed || !this.menu || !this.menu.box) {
            return;
        }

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

        const root = new St.BoxLayout({
            style_class: 't300-root',
            vertical: true,
            x_expand: true
        });

        // --- 1. Hero Header Card ---
        const heroCard = new St.BoxLayout({
            style_class: 't300-hero-card',
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        });

        const artWrap = new St.Bin({
            style_class: 't300-hero-art-wrap',
            y_align: Clutter.ActorAlign.CENTER
        });
        artWrap.set_child(this._createIcon('buds-t300.png', 'audio-headphones-symbolic', 40));
        heroCard.add_child(artWrap);

        const titleCol = new St.BoxLayout({
            style_class: 't300-hero-text-col',
            vertical: true,
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        });
        titleCol.add_child(new St.Label({
            text: 'realme Buds T300',
            style_class: 't300-title'
        }));

        const statusRow = new St.BoxLayout({
            style_class: 't300-status-row',
            y_align: Clutter.ActorAlign.CENTER
        });
        this._statusDot = new St.Widget({
            style_class: 't300-status-dot',
            y_align: Clutter.ActorAlign.CENTER
        });
        statusRow.add_child(this._statusDot);

        this._statusLabel = new St.Label({
            text: 'Checking connection...',
            style_class: 't300-status-text',
            y_align: Clutter.ActorAlign.CENTER
        });
        statusRow.add_child(this._statusLabel);
        titleCol.add_child(statusRow);
        heroCard.add_child(titleCol);

        const actionsBox = new St.BoxLayout({
            style_class: 't300-header-actions',
            y_align: Clutter.ActorAlign.CENTER
        });

        const refreshBtn = new St.Button({
            style_class: 't300-circle-btn',
            can_focus: true,
            reactive: true
        });
        refreshBtn.set_child(new St.Icon({ icon_name: 'view-refresh-symbolic', icon_size: 14 }));
        refreshBtn.connect('clicked', () => {
            this._statusLabel.text = 'Syncing...';
            this._refreshStatus();
        });
        actionsBox.add_child(refreshBtn);

        const prefsBtn = new St.Button({
            style_class: 't300-circle-btn',
            can_focus: true,
            reactive: true
        });
        prefsBtn.set_child(new St.Icon({ icon_name: 'preferences-system-symbolic', icon_size: 14 }));
        prefsBtn.connect('clicked', () => {
            this.menu.close();
            if (this._openPreferencesFn) {
                this._openPreferencesFn();
            }
        });
        actionsBox.add_child(prefsBtn);

        heroCard.add_child(actionsBox);
        root.add_child(heroCard);

        // --- 2. Battery Mini Cards (Left / Right / Case) ---
        const batterySection = new St.BoxLayout({
            style_class: 't300-battery-section',
            vertical: true,
            x_expand: true
        });

        const batteryGrid = new St.BoxLayout({
            style_class: 't300-battery-grid',
            x_expand: true
        });

        const leftCard = this._createBatteryCard('Left', 'battery-level-80-symbolic');
        this._leftIcon = leftCard.icon;
        this._leftVal = leftCard.val;
        this._leftFill = leftCard.fill;
        batteryGrid.add_child(leftCard.card);

        const rightCard = this._createBatteryCard('Right', 'battery-level-80-symbolic');
        this._rightIcon = rightCard.icon;
        this._rightVal = rightCard.val;
        this._rightFill = rightCard.fill;
        batteryGrid.add_child(rightCard.card);

        const caseCard = this._createBatteryCard('Case', 't300-case-symbolic', true);
        this._caseIcon = caseCard.icon;
        this._caseVal = caseCard.val;
        this._caseFill = caseCard.fill;
        batteryGrid.add_child(caseCard.card);

        batterySection.add_child(batteryGrid);

        this._caseFootnote = new St.Label({
            text: 'Checking earbuds...',
            style_class: 't300-footnote',
            x_align: Clutter.ActorAlign.START
        });
        batterySection.add_child(this._caseFootnote);
        root.add_child(batterySection);

        // --- Controls Wrapper (automatically dimmed & locked when disconnected) ---
        this._controlsBox = new St.BoxLayout({
            style_class: 't300-controls-wrap',
            vertical: true,
            x_expand: true
        });

        // --- 3. Noise Control Segmented Bar ---
        const ancSection = this._createSectionBlock('Noise Control');
        const ancTrack = new St.BoxLayout({
            style_class: 't300-segmented-track',
            x_expand: true
        });

        this._ancButtons = {};
        for (const mode of ANC_MODES) {
            const btn = new St.Button({
                style_class: 't300-seg-btn',
                x_expand: true,
                can_focus: true,
                reactive: true
            });
            const inner = new St.BoxLayout({
                style_class: 't300-seg-btn-inner',
                x_align: Clutter.ActorAlign.CENTER,
                y_align: Clutter.ActorAlign.CENTER
            });
            inner.add_child(this._createIcon(mode.icon, 'audio-headphones-symbolic', 14));
            inner.add_child(new St.Label({
                text: mode.label,
                y_align: Clutter.ActorAlign.CENTER
            }));
            btn.set_child(inner);
            btn.connect('clicked', () => this._setNoiseMode(mode.id));
            this._ancButtons[mode.id] = btn;
            ancTrack.add_child(btn);
        }
        ancSection.add_child(ancTrack);
        this._controlsBox.add_child(ancSection);

        // --- 4. Sound Profile 2x2 Grid ---
        const eqSection = this._createSectionBlock('Sound Profile');
        const eqGrid = new St.BoxLayout({
            style_class: 't300-grid-col',
            vertical: true,
            x_expand: true
        });

        this._eqButtons = {};
        for (let r = 0; r < EQ_PRESETS.length; r += 2) {
            const row = new St.BoxLayout({ style_class: 't300-grid-row', x_expand: true });
            for (const preset of EQ_PRESETS.slice(r, r + 2)) {
                const btn = this._createTwoLinePill(
                    't300-eq-symbolic.svg',
                    'multimedia-volume-control-symbolic',
                    preset.label,
                    preset.subtitle,
                    't300-eq-card'
                );
                btn.connect('clicked', () => this._setEqPreset(preset.id));
                this._eqButtons[preset.id] = btn;
                row.add_child(btn);
            }
            eqGrid.add_child(row);
        }
        eqSection.add_child(eqGrid);
        this._controlsBox.add_child(eqSection);

        // --- 5. Features 2x2 Quick Settings Grid ---
        const featSection = this._createSectionBlock('Quick Controls');
        const featGrid = new St.BoxLayout({
            style_class: 't300-grid-col',
            vertical: true,
            x_expand: true
        });

        const featRow1 = new St.BoxLayout({ style_class: 't300-grid-row', x_expand: true });
        this._gamePill = this._createTwoLinePill(
            't300-game-symbolic.svg',
            'input-gaming-symbolic',
            'Game Mode',
            'Low latency',
            't300-feature-pill'
        );
        this._gamePill.connect('clicked', () => {
            if (!this._isConnected) return;
            this._gameMode = !this._gameMode;
            this._setPillActive(this._gamePill, this._gameMode);
            this._runCommand(['--gamemode', this._gameMode ? 'on' : 'off']);
        });
        featRow1.add_child(this._gamePill);

        this._spatialPill = this._createTwoLinePill(
            't300-spatial-symbolic.svg',
            'audio-speakers-symbolic',
            'Spatial 3D',
            '360° surround',
            't300-feature-pill'
        );
        this._spatialPill.connect('clicked', () => {
            if (!this._isConnected) return;
            this._spatialAudio = !this._spatialAudio;
            this._setPillActive(this._spatialPill, this._spatialAudio);
            this._runCommand(['--spatial', this._spatialAudio ? 'on' : 'off']);
        });
        featRow1.add_child(this._spatialPill);
        featGrid.add_child(featRow1);

        const featRow2 = new St.BoxLayout({ style_class: 't300-grid-row', x_expand: true });
        this._boostPill = this._createTwoLinePill(
            't300-boost-symbolic.svg',
            'audio-volume-high-symbolic',
            'Volume Boost',
            'Extra gain',
            't300-feature-pill'
        );
        this._boostPill.connect('clicked', () => {
            if (!this._isConnected) return;
            this._volumeBoost = !this._volumeBoost;
            this._setPillActive(this._boostPill, this._volumeBoost);
            this._runCommand(['--boost', this._volumeBoost ? 'on' : 'off']);
        });
        featRow2.add_child(this._boostPill);

        this._findPill = this._createTwoLinePill(
            't300-find-symbolic.svg',
            'preferences-desktop-notifications-symbolic',
            'Find Buds',
            'Tap to ring',
            't300-feature-pill'
        );
        this._findPill.connect('clicked', () => {
            if (!this._isConnected) return;
            this._ringing = !this._ringing;
            this._updateFindPillUI();
            this._runCommand(['--find', this._ringing ? 'on' : 'off']);
        });
        featRow2.add_child(this._findPill);
        featGrid.add_child(featRow2);

        featSection.add_child(featGrid);
        this._controlsBox.add_child(featSection);

        root.add_child(this._controlsBox);
        containerItem.add_child(root);
        this.menu.addMenuItem(containerItem);

        // --- 6. Footer Device & Firmware Drawer ---
        const sep = new PopupMenu.PopupSeparatorMenuItem();
        sep.add_style_class_name('t300-footer-sep');
        this.menu.addMenuItem(sep);

        this._diagSubmenu = new PopupMenu.PopupSubMenuMenuItem('Device & Firmware');
        this._diagSubmenu.add_style_class_name('t300-diag-item');
        this._fwLeftLabel = new PopupMenu.PopupMenuItem('Left Earbud FW: --', { reactive: false });
        this._fwRightLabel = new PopupMenu.PopupMenuItem('Right Earbud FW: --', { reactive: false });
        this._fwCaseLabel = new PopupMenu.PopupMenuItem('Case Version: --', { reactive: false });
        this._macLabel = new PopupMenu.PopupMenuItem('Bluetooth MAC: --', { reactive: false });
        this._updatedLabel = new PopupMenu.PopupMenuItem('Last Synced: --', { reactive: false });

        this._diagSubmenu.menu.addMenuItem(this._fwLeftLabel);
        this._diagSubmenu.menu.addMenuItem(this._fwRightLabel);
        this._diagSubmenu.menu.addMenuItem(this._fwCaseLabel);
        this._diagSubmenu.menu.addMenuItem(this._macLabel);
        this._diagSubmenu.menu.addMenuItem(this._updatedLabel);
        this.menu.addMenuItem(this._diagSubmenu);
    }

    _createSectionBlock(title) {
        const block = new St.BoxLayout({
            style_class: 't300-section-block',
            vertical: true,
            x_expand: true
        });
        block.add_child(new St.Label({
            text: title,
            style_class: 't300-section-header'
        }));
        return block;
    }

    _createBatteryCard(name, defaultIcon, isCase = false) {
        const card = new St.BoxLayout({
            style_class: 't300-bat-card',
            vertical: true,
            x_expand: true
        });

        const topRow = new St.BoxLayout({
            style_class: 't300-bat-top-row',
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        });
        topRow.add_child(new St.Label({
            text: name,
            style_class: 't300-bat-label',
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        }));

        const icon = isCase
            ? this._createIcon(defaultIcon, 'battery-level-50-symbolic', 14)
            : new St.Icon({ icon_name: defaultIcon, icon_size: 14, style_class: 't300-bat-icon' });
        icon.add_style_class_name('t300-bat-icon');
        topRow.add_child(icon);
        card.add_child(topRow);

        const val = new St.Label({
            text: '--%',
            style_class: 't300-bat-val',
            x_align: Clutter.ActorAlign.START
        });
        card.add_child(val);

        const track = new St.Widget({
            style_class: 't300-bat-track',
            x_align: Clutter.ActorAlign.START
        });
        const fill = new St.Widget({
            style_class: 't300-bat-fill'
        });
        fill.set_style('width: 0px;');
        track.add_child(fill);
        card.add_child(track);

        return { card, icon, val, fill };
    }

    _createTwoLinePill(svgName, fallbackIcon, title, subtitle, styleClass) {
        const btn = new St.Button({
            style_class: styleClass,
            x_expand: true,
            can_focus: true,
            reactive: true
        });

        const inner = new St.BoxLayout({
            style_class: 't300-pill-inner',
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        });

        inner.add_child(this._createIcon(svgName, fallbackIcon, 16));

        const textCol = new St.BoxLayout({
            style_class: 't300-pill-text-col',
            vertical: true,
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        });
        const titleLbl = new St.Label({ text: title, style_class: 't300-pill-title' });
        const subLbl = new St.Label({ text: subtitle, style_class: 't300-pill-sub' });
        textCol.add_child(titleLbl);
        textCol.add_child(subLbl);
        inner.add_child(textCol);

        btn.set_child(inner);
        btn._titleLabel = titleLbl;
        btn._subLabel = subLbl;
        return btn;
    }

    _setBarProgress(fillWidget, level, connected, isDull = false) {
        const valid = connected && level !== undefined && level !== null && level >= 0;
        const pct = valid ? Math.max(0, Math.min(100, level)) : 0;
        const px = valid ? Math.max(4, Math.round((pct / 100) * TRACK_WIDTH_PX)) : 0;
        fillWidget.set_style(`width: ${px}px;`);

        if (valid && pct <= 20) {
            fillWidget.add_style_class_name('t300-bat-fill-low');
        } else {
            fillWidget.remove_style_class_name('t300-bat-fill-low');
        }

        if (isDull) {
            fillWidget.add_style_class_name('t300-bat-fill-dull');
        } else {
            fillWidget.remove_style_class_name('t300-bat-fill-dull');
        }
    }

    _setPillActive(btn, active) {
        if (active) {
            btn.add_style_class_name('active');
        } else {
            btn.remove_style_class_name('active');
        }
    }

    _updateFindPillUI() {
        if (this._ringing && this._isConnected) {
            this._findPill.add_style_class_name('ringing');
            this._findPill._titleLabel.text = 'Stop Ringing';
            this._findPill._subLabel.text = 'Ringing buds...';
        } else {
            this._findPill.remove_style_class_name('ringing');
            this._findPill._titleLabel.text = 'Find Buds';
            this._findPill._subLabel.text = 'Tap to ring';
        }
    }

    _setControlsEnabled(enabled) {
        this._isConnected = enabled;
        if (!this._controlsBox) return;

        if (enabled) {
            this._controlsBox.remove_style_class_name('t300-controls-disabled');
        } else {
            this._controlsBox.add_style_class_name('t300-controls-disabled');
        }

        const interactive = [
            ...Object.values(this._ancButtons),
            ...Object.values(this._eqButtons),
            this._gamePill,
            this._spatialPill,
            this._boostPill,
            this._findPill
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

        const eqId = data.sound_effect && data.sound_effect.preset;
        const eqNice = eqId ? (EQ_LABEL_MAP[eqId] || eqId) : null;
        this._statusDot.add_style_class_name('online');
        this._statusLabel.add_style_class_name('online');
        this._statusLabel.text = eqNice ? `Connected · ${eqNice}` : 'Connected';

        // Battery Data & Visual Progress Bars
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
        this._setBarProgress(this._leftFill, leftLvl, true, false);
        this._setBarProgress(this._rightFill, rightLvl, true, false);

        const isCaseLive = Boolean(caseData.is_live);
        if (isCaseLive) {
            const cLvl = caseData.level ?? 0;
            this._caseVal.text = `${cLvl}%`;
            this._caseVal.remove_style_class_name('t300-bat-val-dull');
            this._caseVal.add_style_class_name('t300-bat-val');
            this._caseIcon.opacity = 255;
            this._setBarProgress(this._caseFill, cLvl, true, false);
            this._caseFootnote.text = 'Case battery live (lid open)';
        } else {
            const lastLvl = caseData.last_known_level ?? 20;
            this._caseVal.text = `${lastLvl}%`;
            this._caseVal.remove_style_class_name('t300-bat-val');
            this._caseVal.add_style_class_name('t300-bat-val-dull');
            this._caseIcon.opacity = 135;
            this._setBarProgress(this._caseFill, lastLvl, true, true);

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

        if (eqId) {
            this._updateEqUI(eqId);
        }

        this._syncingToggles = true;
        if (data.game_mode !== undefined && data.game_mode !== null) {
            this._gameMode = Boolean(data.game_mode);
            this._setPillActive(this._gamePill, this._gameMode);
        }
        if (data.spatial_audio !== undefined && data.spatial_audio !== null) {
            this._spatialAudio = Boolean(data.spatial_audio);
            this._setPillActive(this._spatialPill, this._spatialAudio);
        }
        this._setPillActive(this._boostPill, this._volumeBoost);
        this._updateFindPillUI();
        this._syncingToggles = false;

        const fw = data.firmware || {};
        this._fwLeftLabel.label.text = `Left Earbud FW: ${fw.left_fw || 'Unknown'}`;
        this._fwRightLabel.label.text = `Right Earbud FW: ${fw.right_fw || 'Unknown'}`;
        this._fwCaseLabel.label.text = `Case Version: ${fw.case_fw || 'Unknown'}`;
        this._macLabel.label.text = `Bluetooth MAC: ${data.mac || 'Unknown'}`;
        this._updatedLabel.label.text = `Last Synced: ${data.updated_at || 'Just now'}`;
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
            this._setPillActive(btn, modeId === activeMode);
        }
    }

    _updateEqUI(activePreset) {
        for (const [presetId, btn] of Object.entries(this._eqButtons)) {
            this._setPillActive(btn, presetId === activePreset);
        }
    }

    _applyDisconnected(reason) {
        if (this._destroyed) return;

        this._latestData = null;
        this._ringing = false;
        this._setControlsEnabled(false);

        this._statusDot.remove_style_class_name('online');
        this._statusLabel.remove_style_class_name('online');
        this._statusLabel.text = 'Disconnected';

        this._panelLabel.hide();
        this._panelIcon.opacity = 135;

        this._leftVal.text = '--%';
        this._rightVal.text = '--%';
        this._caseVal.text = '--%';
        this._caseVal.remove_style_class_name('t300-bat-val');
        this._caseVal.add_style_class_name('t300-bat-val-dull');

        this._leftIcon.icon_name = 'battery-missing-symbolic';
        this._rightIcon.icon_name = 'battery-missing-symbolic';
        this._setBarProgress(this._leftFill, null, false, false);
        this._setBarProgress(this._rightFill, null, false, false);
        this._setBarProgress(this._caseFill, null, false, true);

        this._caseFootnote.text = reason ? `${reason} · Controls locked` : 'Connect earbuds to unlock controls';

        for (const btn of Object.values(this._ancButtons)) {
            this._setPillActive(btn, false);
        }
        for (const btn of Object.values(this._eqButtons)) {
            this._setPillActive(btn, false);
        }
        this._setPillActive(this._gamePill, false);
        this._setPillActive(this._spatialPill, false);
        this._setPillActive(this._boostPill, false);
        this._updateFindPillUI();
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
