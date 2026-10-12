/**
 * Realme Buds T300 Controller & Monitor GNOME Extension
 * Compatible with GNOME Shell 45+ (including 46, 47, 48)
 *
 * Reverse-engineered Bluetooth controller for Realme Buds T300 earbuds.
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

const POLL_INTERVAL_SECONDS = 8;

const ANC_MODES = [
    { id: 'anc', label: 'ANC', icon: 'audio-volume-muted-symbolic' },
    { id: 'transparency', label: 'Transparency', icon: 'audio-input-microphone-symbolic' },
    { id: 'normal', label: 'Off', icon: 'action-unavailable-symbolic' }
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
    _init(extensionPath) {
        super._init(0.0, 'Realme Buds T300 Control');

        this._extensionPath = extensionPath;
        this._scriptPath = this._locateControllerScript();
        this._cancellable = new Gio.Cancellable();
        this._timeoutId = null;
        this._syncingToggles = false;
        this._ringing = false;

        this._buildPanelWidget();
        this._buildPopupMenu();

        // Initial fetch
        this._refreshStatus();

        // Recurring background poll
        this._timeoutId = GLib.timeout_add_seconds(GLib.PRIORITY_DEFAULT, POLL_INTERVAL_SECONDS, () => {
            this._refreshStatus();
            return GLib.SOURCE_CONTINUE;
        });

        // Also refresh whenever menu is opened
        this.menu.connect('open-state-changed', (menu, isOpen) => {
            if (isOpen) {
                this._refreshStatus();
            }
        });
    }

    _locateControllerScript() {
        const candidates = [
            GLib.build_filenamev([this._extensionPath, 'core', 'realme_t300_controller.py']),
            GLib.build_filenamev([this._extensionPath, '..', 'core', 'realme_t300_controller.py']),
            '/home/jyotiska/Downloads/realme-link-apk/realme-t300-control/core/realme_t300_controller.py',
            GLib.build_filenamev([GLib.get_home_dir(), '.local', 'share', 'gnome-shell', 'extensions', 'realme-t300-control@jyotiska222.github.com', 'core', 'realme_t300_controller.py'])
        ];

        for (const path of candidates) {
            if (GLib.file_test(path, GLib.FileTest.EXISTS)) {
                return path;
            }
        }
        return candidates[0];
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
        this._panelLabel.hide();
        box.add_child(this._panelLabel);

        this.add_child(box);
    }

    _buildPopupMenu() {
        // --- 1. Header with Connection Badge and Refresh Button ---
        const headerItem = new PopupMenu.PopupBaseMenuItem({ reactive: false, can_focus: false });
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

        const refreshBtn = new St.Button({
            style_class: 't300-refresh-btn',
            can_focus: true,
            reactive: true
        });
        refreshBtn.set_child(new St.Icon({
            icon_name: 'view-refresh-symbolic',
            icon_size: 14
        }));
        refreshBtn.connect('clicked', () => this._refreshStatus());
        headerBox.add_child(refreshBtn);

        headerItem.add_child(headerBox);
        this.menu.addMenuItem(headerItem);

        // --- 2. Battery Dashboard Card ---
        const batteryCardItem = new PopupMenu.PopupBaseMenuItem({ reactive: false, can_focus: false });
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
        const leftCol = this._createBatteryColumn('Left Bud', 'battery-level-80-symbolic');
        this._leftIcon = leftCol.icon;
        this._leftVal = leftCol.val;
        batteryRow.add_child(leftCol.box);

        // Right earbud
        const rightCol = this._createBatteryColumn('Right Bud', 'battery-level-80-symbolic');
        this._rightIcon = rightCol.icon;
        this._rightVal = rightCol.val;
        batteryRow.add_child(rightCol.box);

        // Case
        const caseCol = this._createBatteryColumn('Case', 'battery-level-20-symbolic');
        this._caseIcon = caseCol.icon;
        this._caseVal = caseCol.val;
        batteryRow.add_child(caseCol.box);

        cardBox.add_child(batteryRow);

        this._caseFootnote = new St.Label({
            text: '* Last monitored battery (case closed)',
            style_class: 't300-footnote'
        });
        cardBox.add_child(this._caseFootnote);

        batteryCardItem.add_child(cardBox);
        this.menu.addMenuItem(batteryCardItem);

        this.menu.addMenuItem(new PopupMenu.PopupSeparatorMenuItem());

        // --- 3. Noise Cancellation Segmented Buttons ---
        this._addSectionTitle('Noise Cancellation');
        const ancItem = new PopupMenu.PopupBaseMenuItem({ reactive: false, can_focus: false });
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

        // --- 4. Equalizer Presets ---
        this._addSectionTitle('Equalizer Presets');
        const eqItem = new PopupMenu.PopupBaseMenuItem({ reactive: false, can_focus: false });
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

        this.menu.addMenuItem(new PopupMenu.PopupSeparatorMenuItem());

        // --- 5. Feature Switches ---
        this._addSectionTitle('Features');

        // Game Mode
        this._gameModeSwitch = new PopupMenu.PopupSwitchMenuItem('⚡ Game Mode (Low Latency)', false);
        this._gameModeSwitch.connect('toggled', (item, state) => {
            if (!this._syncingToggles) {
                this._runCommand(['--gamemode', state ? 'on' : 'off']);
            }
        });
        this.menu.addMenuItem(this._gameModeSwitch);

        // 3D Spatial Audio
        this._spatialSwitch = new PopupMenu.PopupSwitchMenuItem('🌐 3D Spatial Audio', false);
        this._spatialSwitch.connect('toggled', (item, state) => {
            if (!this._syncingToggles) {
                this._runCommand(['--spatial', state ? 'on' : 'off']);
            }
        });
        this.menu.addMenuItem(this._spatialSwitch);

        // High Volume Boost
        this._boostSwitch = new PopupMenu.PopupSwitchMenuItem('🔊 High Volume Boost', false);
        this._boostSwitch.connect('toggled', (item, state) => {
            if (!this._syncingToggles) {
                this._runCommand(['--boost', state ? 'on' : 'off']);
            }
        });
        this.menu.addMenuItem(this._boostSwitch);

        this.menu.addMenuItem(new PopupMenu.PopupSeparatorMenuItem());

        // --- 6. Utilities & Diagnostics ---
        this._findItem = new PopupMenu.PopupMenuItem('🔔 Ring / Find Earbuds');
        this._findItem.connect('activate', () => {
            this._ringing = !this._ringing;
            this._runCommand(['--find', this._ringing ? 'on' : 'off']);
            this._findItem.label.text = this._ringing ? '🔕 Stop Ringing Earbuds' : '🔔 Ring / Find Earbuds';
        });
        this.menu.addMenuItem(this._findItem);

        // Firmware & Diagnostics Submenu
        this._diagSubmenu = new PopupMenu.PopupSubMenuMenuItem('ℹ️ Device Info & Firmware');
        this._fwLeftLabel = new PopupMenu.PopupMenuItem('• Left FW: --', { reactive: false });
        this._fwRightLabel = new PopupMenu.PopupMenuItem('• Right FW: --', { reactive: false });
        this._fwCaseLabel = new PopupMenu.PopupMenuItem('• Case Version: --', { reactive: false });
        this._macLabel = new PopupMenu.PopupMenuItem('• MAC: --', { reactive: false });
        this._updatedLabel = new PopupMenu.PopupMenuItem('• Last Sync: --', { reactive: false });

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
            icon_size: 16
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
        const label = new St.Label({
            text: title,
            style_class: 't300-section-label'
        });
        item.add_child(label);
        this.menu.addMenuItem(item);
    }

    async _execPython(args) {
        return new Promise((resolve, reject) => {
            try {
                const proc = Gio.Subprocess.new(
                    ['python3', this._scriptPath, ...args, '--json'],
                    Gio.SubprocessFlags.STDOUT_PIPE | Gio.SubprocessFlags.STDERR_PIPE
                );

                proc.communicate_utf8_async(null, this._cancellable, (proc, res) => {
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
        try {
            const data = await this._execPython([]);
            this._applyStatus(data);
        } catch (e) {
            this._applyDisconnected(e.message);
        }
    }

    async _setNoiseMode(mode) {
        // Immediate UI highlight for instant feedback
        this._updateNoiseModeUI(mode);
        try {
            const data = await this._execPython(['--anc', mode]);
            this._applyStatus(data);
        } catch (e) {
            console.error(`[RealmeT300] Error setting ANC mode: ${e.message}`);
        }
    }

    async _setEqPreset(preset) {
        this._updateEqUI(preset);
        try {
            const data = await this._execPython(['--eq', preset]);
            this._applyStatus(data);
        } catch (e) {
            console.error(`[RealmeT300] Error setting EQ preset: ${e.message}`);
        }
    }

    async _runCommand(cmdArgs) {
        try {
            const data = await this._execPython(cmdArgs);
            this._applyStatus(data);
        } catch (e) {
            console.error(`[RealmeT300] Command error: ${e.message}`);
        }
    }

    _applyStatus(data) {
        if (!data || !data.connected) {
            this._applyDisconnected(data ? data.error : 'Not connected');
            return;
        }

        // Connection Badge
        this._badge.text = 'Connected';
        this._badge.style_class = 't300-badge t300-badge-connected';

        // Battery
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

        // Case battery logic:
        const isCaseLive = caseData.is_live;
        if (isCaseLive) {
            this._caseVal.text = `${caseData.level}%`;
            this._caseIcon.icon_name = getBatteryIcon(caseData.level, caseData.charging);
            this._caseFootnote.text = '🟢 Case open (live reporting active)';
        } else {
            const lastLvl = caseData.last_known_level ?? 0;
            this._caseVal.text = `${lastLvl}%*`;
            this._caseIcon.icon_name = getBatteryIcon(lastLvl, caseData.last_known_charging);
            this._caseFootnote.text = '* Last monitored battery (case closed)';
        }

        // Top bar panel summary text
        this._panelLabel.text = `${leftLvl}% | ${rightLvl}% | ${isCaseLive ? caseData.level : (caseData.last_known_level ?? 0)}%${isCaseLive ? '' : '*'}`;
        this._panelLabel.show();
        this._panelIcon.opacity = 255;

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
        this._fwLeftLabel.label.text = `• Left FW: ${fw.left_fw || 'Unknown'}`;
        this._fwRightLabel.label.text = `• Right FW: ${fw.right_fw || 'Unknown'}`;
        this._fwCaseLabel.label.text = `• Case Version: ${fw.case_fw || 'Unknown'}`;
        this._macLabel.label.text = `• MAC: ${data.mac || 'Unknown'}`;
        this._updatedLabel.label.text = `• Last Sync: ${data.updated_at || 'Just now'}`;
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
        this._badge.text = 'Disconnected';
        this._badge.style_class = 't300-badge t300-badge-disconnected';

        this._panelLabel.hide();
        this._panelIcon.opacity = 140;

        this._leftVal.text = '--%';
        this._rightVal.text = '--%';
        this._caseVal.text = '--%*';
        this._caseFootnote.text = reason ? `(${reason})` : '(Not connected)';

        for (const btn of Object.values(this._ancButtons)) {
            btn.remove_style_class_name('active');
        }
        for (const btn of Object.values(this._eqButtons)) {
            btn.remove_style_class_name('active');
        }
    }

    destroy() {
        if (this._timeoutId) {
            GLib.source_remove(this._timeoutId);
            this._timeoutId = null;
        }
        if (this._cancellable) {
            this._cancellable.cancel();
            this._cancellable = null;
        }
        super.destroy();
    }
});

export default class RealmeT300Extension extends Extension {
    enable() {
        this._indicator = new RealmeT300Indicator(this.path);
        Main.panel.addToStatusArea(this.uuid, this._indicator);
    }

    disable() {
        if (this._indicator) {
            this._indicator.destroy();
            this._indicator = null;
        }
    }
}
