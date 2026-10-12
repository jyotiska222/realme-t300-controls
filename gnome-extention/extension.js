/**
 * Realme Buds T300 Controller & Monitor GNOME Extension
 * Compatible with GNOME Shell 45+ (including 46, 47, 48)
 *
 * Reverse-engineered Bluetooth controller for Realme Buds T300 earbuds.
 * Ultra-compact, modern Libadwaita design with theme and accent color synchronization.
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
    { id: 'anc', label: 'ANC' },
    { id: 'transparency', label: 'Transparency' },
    { id: 'normal', label: 'Off' }
];

const EQ_PRESETS = [
    { id: 'pure', label: 'Pure Bass' },
    { id: 'bass', label: 'Bass Boost+' },
    { id: 'balanced', label: 'Balanced' },
    { id: 'clear', label: 'Clear' }
];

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
        this._latestData = null;
        this._errorCount = 0;
        this._destroyed = false;
        this._execQueue = Promise.resolve();

        // Interface settings for system accent & dark/light theme
        this._interfaceSettings = new Gio.Settings({ schema_id: 'org.gnome.desktop.interface' });

        this._buildPanelWidget();
        this._buildPopupMenu();
        this._applySystemTheme();

        // Listen for GNOME accent color and theme changes
        this._accentSignalId = this._interfaceSettings.connect('changed::accent-color', () => {
            this._applySystemTheme();
        });
        this._themeSignalId = this._interfaceSettings.connect('changed::color-scheme', () => {
            this._applySystemTheme();
        });

        // Listen for extension settings changes
        this._settingsSignals = [
            this._settings.connect('changed::panel-display-mode', () => this._updatePanelText()),
            this._settings.connect('changed::battery-format', () => this._updatePanelText()),
            this._settings.connect('changed::poll-interval', () => this._resetPollTimer()),
            this._settings.connect('changed::last-case-battery', () => this._refreshStatus())
        ];

        // Connect directly to BlueZ DBus for instantaneous connect/disconnect detection
        this._initBluez();

        // Initial status fetch
        this._refreshStatus();

        // Background poll timer
        this._resetPollTimer();

        // Refresh whenever menu opens
        this._menuOpenSignalId = this.menu.connect('open-state-changed', (menu, isOpen) => {
            if (isOpen) {
                this._refreshStatus();
            }
        });
    }

    _locateControllerScript() {
        const candidates = [
            GLib.build_filenamev([this._extensionPath, 'core', 'realme_t300_controller.py']),
            GLib.build_filenamev([this._extensionPath, 'realme_t300_controller.py']),
            GLib.build_filenamev([this._extensionPath, '..', 'core', 'realme_t300_controller.py']),
            '/home/jyotiska/Downloads/realme-link-apk/realme-t300-control/core/realme_t300_controller.py',
            GLib.build_filenamev([GLib.get_home_dir(), '.local', 'share', 'gnome-shell', 'extensions', 'realme-t300-control@jyotiska222.github.com', 'core', 'realme_t300_controller.py']),
            GLib.build_filenamev([GLib.get_home_dir(), '.local', 'share', 'gnome-shell', 'extensions', 'realme-t300-control@jyotiska222.github.com', 'realme_t300_controller.py'])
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
                            dev.Address === 'B0:A3:F2_6D_21_DE' ||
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

        // Remove previous accent classes
        const accents = ['blue', 'teal', 'green', 'yellow', 'orange', 'red', 'pink', 'purple', 'slate'];
        for (const a of accents) {
            this.menu.box.remove_style_class_name(`accent-${a}`);
        }
        this.menu.box.remove_style_class_name('theme-light');
        this.menu.box.remove_style_class_name('theme-dark');

        // Apply new classes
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
        // --- 1. Header (Compact: Device Title, Status Badge, Refresh, Settings) ---
        const headerItem = new PopupMenu.PopupBaseMenuItem({ reactive: false, can_focus: false });
        headerItem.add_style_class_name('t300-compact-item');
        const headerBox = new St.BoxLayout({
            style_class: 't300-header-box',
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        });

        const titleLabel = new St.Label({
            text: 'Realme Buds T300',
            style_class: 't300-title',
            x_expand: true,
            y_align: Clutter.ActorAlign.CENTER
        });
        headerBox.add_child(titleLabel);

        this._badge = new St.Label({
            text: 'Checking...',
            style_class: 't300-badge t300-badge-disconnected',
            y_align: Clutter.ActorAlign.CENTER
        });
        headerBox.add_child(this._badge);

        // Refresh Button
        const refreshBtn = new St.Button({
            style_class: 't300-icon-btn',
            can_focus: true,
            reactive: true
        });
        refreshBtn.set_child(new St.Icon({
            icon_name: 'view-refresh-symbolic',
            icon_size: 14,
            style_class: 'system-status-icon'
        }));
        refreshBtn.connect('clicked', () => this._refreshStatus());
        headerBox.add_child(refreshBtn);

        // Settings Button (preferences-system-symbolic)
        const prefsBtn = new St.Button({
            style_class: 't300-icon-btn',
            can_focus: true,
            reactive: true
        });
        prefsBtn.set_child(new St.Icon({
            icon_name: 'preferences-system-symbolic',
            icon_size: 14,
            style_class: 'system-status-icon'
        }));
        prefsBtn.connect('clicked', () => {
            this.menu.close();
            if (this._openPreferencesFn) {
                this._openPreferencesFn();
            }
        });
        headerBox.add_child(prefsBtn);

        headerItem.add_child(headerBox);
        this.menu.addMenuItem(headerItem);

        // --- 2. Battery Dashboard Card (Compact, Live Deep White / Cached Dull) ---
        const batteryCardItem = new PopupMenu.PopupBaseMenuItem({ reactive: false, can_focus: false });
        batteryCardItem.add_style_class_name('t300-compact-item');
        const cardBox = new St.BoxLayout({
            style_class: 't300-card',
            vertical: true,
            x_expand: true
        });

        const batteryRow = new St.BoxLayout({
            style_class: 't300-battery-row',
            x_expand: true
        });

        // Left earbud
        const leftCol = this._createBatteryColumn('Left', 'battery-level-80-symbolic');
        this._leftIcon = leftCol.icon;
        this._leftVal = leftCol.val;
        batteryRow.add_child(leftCol.box);

        // Right earbud
        const rightCol = this._createBatteryColumn('Right', 'battery-level-80-symbolic');
        this._rightIcon = rightCol.icon;
        this._rightVal = rightCol.val;
        batteryRow.add_child(rightCol.box);

        // Case (Live deep white / Cached dull without asterisk)
        const caseCol = this._createBatteryColumn('Case', 'battery-level-20-symbolic');
        this._caseIcon = caseCol.icon;
        this._caseVal = caseCol.val;
        batteryRow.add_child(caseCol.box);

        cardBox.add_child(batteryRow);

        // Case Footnote text showing live or last updated time
        this._caseFootnote = new St.Label({
            text: 'Case battery cached',
            style_class: 't300-footnote',
            x_align: Clutter.ActorAlign.CENTER
        });
        cardBox.add_child(this._caseFootnote);

        batteryCardItem.add_child(cardBox);
        this.menu.addMenuItem(batteryCardItem);

        // --- 3. Noise Cancellation (Compact) ---
        this._addSectionTitle('Noise Control');
        const ancItem = new PopupMenu.PopupBaseMenuItem({ reactive: false, can_focus: false });
        ancItem.add_style_class_name('t300-compact-item');
        const ancBox = new St.BoxLayout({
            style_class: 't300-btn-row',
            x_expand: true
        });

        this._ancButtons = {};
        for (const mode of ANC_MODES) {
            const btn = new St.Button({
                label: mode.label,
                style_class: 't300-btn',
                x_expand: true,
                can_focus: true,
                reactive: true
            });
            btn.connect('clicked', () => this._setNoiseMode(mode.id));
            this._ancButtons[mode.id] = btn;
            ancBox.add_child(btn);
        }
        ancItem.add_child(ancBox);
        this.menu.addMenuItem(ancItem);

        // --- 4. Equalizer Presets (Compact) ---
        this._addSectionTitle('Sound Profile');
        const eqItem = new PopupMenu.PopupBaseMenuItem({ reactive: false, can_focus: false });
        eqItem.add_style_class_name('t300-compact-item');
        const eqBox = new St.BoxLayout({
            style_class: 't300-eq-grid',
            x_expand: true
        });

        this._eqButtons = {};
        for (const preset of EQ_PRESETS) {
            const btn = new St.Button({
                label: preset.label,
                style_class: 't300-btn',
                x_expand: true,
                can_focus: true,
                reactive: true
            });
            btn.connect('clicked', () => this._setEqPreset(preset.id));
            this._eqButtons[preset.id] = btn;
            eqBox.add_child(btn);
        }
        eqItem.add_child(eqBox);
        this.menu.addMenuItem(eqItem);

        // Subtle separator
        this.menu.addMenuItem(new PopupMenu.PopupSeparatorMenuItem());

        // --- 5. Features (Compact Switches) ---
        this._addSectionTitle('Features');

        // Game Mode
        this._gameModeSwitch = new PopupMenu.PopupSwitchMenuItem('Game Mode (Low Latency)', false);
        this._gameModeSwitch.add_style_class_name('t300-compact-item');
        this._gameModeSwitch.connect('toggled', (item, state) => {
            if (!this._syncingToggles) {
                this._runCommand(['--gamemode', state ? 'on' : 'off']);
            }
        });
        this.menu.addMenuItem(this._gameModeSwitch);

        // Spatial Audio
        this._spatialSwitch = new PopupMenu.PopupSwitchMenuItem('Spatial Audio (3D)', false);
        this._spatialSwitch.add_style_class_name('t300-compact-item');
        this._spatialSwitch.connect('toggled', (item, state) => {
            if (!this._syncingToggles) {
                this._runCommand(['--spatial', state ? 'on' : 'off']);
            }
        });
        this.menu.addMenuItem(this._spatialSwitch);

        // Volume Boost
        this._boostSwitch = new PopupMenu.PopupSwitchMenuItem('Volume Boost', false);
        this._boostSwitch.add_style_class_name('t300-compact-item');
        this._boostSwitch.connect('toggled', (item, state) => {
            if (!this._syncingToggles) {
                this._runCommand(['--boost', state ? 'on' : 'off']);
            }
        });
        this.menu.addMenuItem(this._boostSwitch);

        // --- 6. Utilities & Device Information ---
        this._findItem = new PopupMenu.PopupMenuItem('Find Earbuds');
        this._findItem.add_style_class_name('t300-compact-item');
        this._findItem.connect('activate', () => {
            this._ringing = !this._ringing;
            this._runCommand(['--find', this._ringing ? 'on' : 'off']);
            this._findItem.label.text = this._ringing ? 'Stop Ringing' : 'Find Earbuds';
        });
        this.menu.addMenuItem(this._findItem);

        // Device Information Submenu
        this._diagSubmenu = new PopupMenu.PopupSubMenuMenuItem('Device Information');
        this._diagSubmenu.add_style_class_name('t300-compact-item');
        this._fwLeftLabel = new PopupMenu.PopupMenuItem('Left Earbud: --', { reactive: false });
        this._fwRightLabel = new PopupMenu.PopupMenuItem('Right Earbud: --', { reactive: false });
        this._fwCaseLabel = new PopupMenu.PopupMenuItem('Case Version: --', { reactive: false });
        this._macLabel = new PopupMenu.PopupMenuItem('Bluetooth MAC: --', { reactive: false });
        this._updatedLabel = new PopupMenu.PopupMenuItem('Last Updated: --', { reactive: false });

        this._diagSubmenu.menu.addMenuItem(this._fwLeftLabel);
        this._diagSubmenu.menu.addMenuItem(this._fwRightLabel);
        this._diagSubmenu.menu.addMenuItem(this._fwCaseLabel);
        this._diagSubmenu.menu.addMenuItem(this._macLabel);
        this._diagSubmenu.menu.addMenuItem(this._updatedLabel);
        this.menu.addMenuItem(this._diagSubmenu);
    }

    _createBatteryColumn(name, defaultIcon) {
        const box = new St.BoxLayout({
            style_class: 't300-battery-item',
            vertical: true,
            x_expand: true,
            x_align: Clutter.ActorAlign.CENTER
        });

        const iconRow = new St.BoxLayout({
            style_class: 't300-battery-icon-row',
            x_align: Clutter.ActorAlign.CENTER
        });

        const icon = new St.Icon({
            icon_name: defaultIcon,
            icon_size: 15
        });
        iconRow.add_child(icon);

        const lbl = new St.Label({
            text: name,
            style_class: 't300-battery-title'
        });
        iconRow.add_child(lbl);

        box.add_child(iconRow);

        const val = new St.Label({
            text: '--%',
            style_class: 't300-battery-val',
            x_align: Clutter.ActorAlign.CENTER
        });
        box.add_child(val);

        return { box, icon, val };
    }

    _addSectionTitle(title) {
        const item = new PopupMenu.PopupBaseMenuItem({ reactive: false, can_focus: false });
        item.add_style_class_name('t300-compact-item');
        const label = new St.Label({
            text: title,
            style_class: 't300-section-label'
        });
        item.add_child(label);
        this.menu.addMenuItem(item);
    }

    async _execPython(args) {
        // Serialize execution queue so RFCOMM socket is never concurrently accessed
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
        if (this._destroyed) {
            return;
        }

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
        if (this._isBluezDisconnected()) {
            return;
        }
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
        if (this._isBluezDisconnected()) {
            return;
        }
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
        if (this._isBluezDisconnected()) {
            return;
        }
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
        if (this._destroyed) {
            return;
        }

        if (!data || !data.connected) {
            this._applyDisconnected(data ? data.error : 'Not connected');
            return;
        }

        this._errorCount = 0;

        // Connection Badge
        this._badge.text = 'Connected';
        this._badge.style_class = 't300-badge t300-badge-connected';

        // Battery Data
        const bat = data.battery || {};
        const left = bat.left || {};
        const right = bat.right || {};
        const caseData = bat.case || {};

        const leftLvl = left.level ?? '--';
        const rightLvl = right.level ?? '--';
        this._leftVal.text = `${leftLvl}%`;
        this._rightVal.text = `${rightLvl}%`;

        this._leftIcon.icon_name = getBatteryIcon(left.level, left.charging);
        this._rightIcon.icon_name = getBatteryIcon(right.level, right.charging);

        // Case battery logic: Deep white if live, dull/faded if cached (NO ASTERISK)
        const isCaseLive = Boolean(caseData.is_live);
        if (isCaseLive) {
            this._caseVal.text = `${caseData.level}%`;
            this._caseVal.remove_style_class_name('t300-battery-val-dull');
            this._caseVal.add_style_class_name('t300-battery-val');
            this._caseIcon.opacity = 255;
            this._caseIcon.icon_name = getBatteryIcon(caseData.level, caseData.charging);
            this._caseFootnote.text = 'Case battery live (open)';
        } else {
            const lastLvl = caseData.last_known_level ?? 20;
            this._caseVal.text = `${lastLvl}%`;
            this._caseVal.remove_style_class_name('t300-battery-val');
            this._caseVal.add_style_class_name('t300-battery-val-dull');
            this._caseIcon.opacity = 140;
            this._caseIcon.icon_name = getBatteryIcon(lastLvl, caseData.last_known_charging);

            if (caseData.last_known_time) {
                const parts = caseData.last_known_time.split(' ');
                const timeStr = parts.length > 1 ? parts[1].slice(0, 5) : caseData.last_known_time;
                this._caseFootnote.text = `Case battery last updated at ${timeStr}`;
            } else {
                this._caseFootnote.text = 'Case battery cached';
            }
        }

        // Top bar panel update
        this._updatePanelText();

        // Noise Control UI
        if (data.noise_control && data.noise_control.mode) {
            this._updateNoiseModeUI(data.noise_control.mode);
        }

        // EQ UI
        if (data.sound_effect && data.sound_effect.preset) {
            this._updateEqUI(data.sound_effect.preset);
        }

        // Switches
        this._syncingToggles = true;
        if (data.game_mode !== undefined && data.game_mode !== null) {
            this._gameModeSwitch.setToggleState(Boolean(data.game_mode));
        }
        if (data.spatial_audio !== undefined && data.spatial_audio !== null) {
            this._spatialSwitch.setToggleState(Boolean(data.spatial_audio));
        }
        this._syncingToggles = false;

        // Diagnostics
        const fw = data.firmware || {};
        this._fwLeftLabel.label.text = `Left Earbud: ${fw.left_fw || 'Unknown'}`;
        this._fwRightLabel.label.text = `Right Earbud: ${fw.right_fw || 'Unknown'}`;
        this._fwCaseLabel.label.text = `Case Version: ${fw.case_fw || 'Unknown'}`;
        this._macLabel.label.text = `Bluetooth MAC: ${data.mac || 'Unknown'}`;
        this._updatedLabel.label.text = `Last Updated: ${data.updated_at || 'Just now'}`;
    }

    _updatePanelText() {
        if (this._destroyed) {
            return;
        }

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
            this._panelIcon.opacity = 140;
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
            // compact without asterisk
            this._panelLabel.text = `${lLvl}% · ${rLvl}% · ${cLvl}%`;
        }

        this._panelLabel.show();
    }

    _updateNoiseModeUI(activeMode) {
        for (const [modeId, btn] of Object.entries(this._ancButtons)) {
            if (modeId === activeMode) {
                btn.add_style_class_name('active');
            } else {
                btn.remove_style_class_name('active');
            }
        }
    }

    _updateEqUI(activePreset) {
        for (const [presetId, btn] of Object.entries(this._eqButtons)) {
            if (presetId === activePreset) {
                btn.add_style_class_name('active');
            } else {
                btn.remove_style_class_name('active');
            }
        }
    }

    _applyDisconnected(reason) {
        if (this._destroyed) {
            return;
        }

        this._latestData = null;
        this._badge.text = 'Disconnected';
        this._badge.style_class = 't300-badge t300-badge-disconnected';

        this._panelLabel.hide();
        this._panelIcon.opacity = 140;

        this._leftVal.text = '--%';
        this._rightVal.text = '--%';
        this._caseVal.text = '--%';
        this._caseVal.remove_style_class_name('t300-battery-val');
        this._caseVal.add_style_class_name('t300-battery-val-dull');
        this._caseFootnote.text = reason ? `(${reason})` : '(Not connected)';

        for (const btn of Object.values(this._ancButtons)) {
            btn.remove_style_class_name('active');
        }
        for (const btn of Object.values(this._eqButtons)) {
            btn.remove_style_class_name('active');
        }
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
