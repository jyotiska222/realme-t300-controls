/**
 * Realme Buds T300 Extension Preferences
 * Built with Libadwaita for GNOME Shell 45+
 */

import Adw from 'gi://Adw';
import Gio from 'gi://Gio';
import GLib from 'gi://GLib';
import Gtk from 'gi://Gtk';

import { ExtensionPreferences, gettext as _ } from 'resource:///org/gnome/Shell/Extensions/js/extensions/prefs.js';

export default class RealmeT300Preferences extends ExtensionPreferences {
    fillPreferencesWindow(window) {
        const settings = this.getSettings();

        const page = new Adw.PreferencesPage({
            title: _('General'),
            icon_name: 'audio-headphones-symbolic'
        });

        // --- Placement & Display ---
        const placementGroup = new Adw.PreferencesGroup({
            title: _('Top Panel Placement & Display'),
            description: _('Configure where and how the indicator appears in the GNOME top bar')
        });

        // Position: Right, Center, Left
        const posModel = new Gtk.StringList();
        posModel.append(_('Right Box (System Status Area)'));
        posModel.append(_('Center Box (Clock Area)'));
        posModel.append(_('Left Box (Activities Area)'));
        const posMap = ['right', 'center', 'left'];

        const currentPos = settings.get_string('panel-position');
        let selectedPosIdx = posMap.indexOf(currentPos);
        if (selectedPosIdx < 0) selectedPosIdx = 0;

        const posRow = new Adw.ComboRow({
            title: _('Panel Position'),
            subtitle: _('Which section of the GNOME top bar to dock the indicator into'),
            model: posModel,
            selected: selectedPosIdx
        });
        posRow.connect('notify::selected', () => {
            settings.set_string('panel-position', posMap[posRow.selected]);
        });
        placementGroup.add(posRow);

        // Position offset / index
        const indexRow = new Adw.SpinRow({
            title: _('Position Offset'),
            subtitle: _('Order priority within the selected panel box (0 is outermost)'),
            adjustment: new Gtk.Adjustment({
                lower: 0,
                upper: 15,
                step_increment: 1,
                page_increment: 1,
                page_size: 0,
                value: settings.get_int('panel-index')
            })
        });
        settings.bind('panel-index', indexRow, 'value', Gio.SettingsBindFlags.DEFAULT);
        placementGroup.add(indexRow);

        // Display Mode: Icon & Battery, Icon Only, Battery Only
        const dispModel = new Gtk.StringList();
        dispModel.append(_('Icon & Battery Percentage'));
        dispModel.append(_('Icon Only'));
        dispModel.append(_('Battery Percentage Only'));
        const dispMap = ['icon-and-battery', 'icon-only', 'battery-only'];

        const currentDisp = settings.get_string('panel-display-mode');
        let selectedDispIdx = dispMap.indexOf(currentDisp);
        if (selectedDispIdx < 0) selectedDispIdx = 0;

        const dispRow = new Adw.ComboRow({
            title: _('Display Style'),
            subtitle: _('Show headphones icon, battery text, or both'),
            model: dispModel,
            selected: selectedDispIdx
        });
        dispRow.connect('notify::selected', () => {
            settings.set_string('panel-display-mode', dispMap[dispRow.selected]);
        });
        placementGroup.add(dispRow);

        // Battery Text Format
        const fmtModel = new Gtk.StringList();
        fmtModel.append(_('Compact (e.g. 50% · 50% · 20%*)'));
        fmtModel.append(_('Labeled (e.g. L: 50% R: 50% C: 20%*)'));
        fmtModel.append(_('Earbuds Only (e.g. 50% · 50%)'));
        const fmtMap = ['compact', 'labeled', 'buds-only'];

        const currentFmt = settings.get_string('battery-format');
        let selectedFmtIdx = fmtMap.indexOf(currentFmt);
        if (selectedFmtIdx < 0) selectedFmtIdx = 0;

        const fmtRow = new Adw.ComboRow({
            title: _('Battery Text Format'),
            subtitle: _('Formatting style for battery levels shown in the panel label'),
            model: fmtModel,
            selected: selectedFmtIdx
        });
        fmtRow.connect('notify::selected', () => {
            settings.set_string('battery-format', fmtMap[fmtRow.selected]);
        });
        placementGroup.add(fmtRow);

        page.add(placementGroup);

        // --- Case Battery Calibration ---
        const caseGroup = new Adw.PreferencesGroup({
            title: _('Charging Case Battery Calibration'),
            description: _('TWS charging cases lack Bluetooth radios and only report battery levels over physical pins when the lid is opened with buds inside. You can manually calibrate the last known charge level below.')
        });

        const caseSpinRow = new Adw.SpinRow({
            title: _('Recorded Case Battery Level'),
            subtitle: _('Calibrate the recorded case battery percentage'),
            adjustment: new Gtk.Adjustment({
                lower: 0,
                upper: 100,
                step_increment: 5,
                page_increment: 10,
                page_size: 0,
                value: settings.get_int('last-case-battery')
            })
        });

        const saveBtn = new Gtk.Button({
            label: _('Apply'),
            valign: Gtk.Align.CENTER
        });
        saveBtn.add_css_class('suggested-action');
        caseSpinRow.add_suffix(saveBtn);

        const applyCaseBattery = (val) => {
            const clamped = Math.max(0, Math.min(100, Math.round(val)));
            settings.set_int('last-case-battery', clamped);
            try {
                const candidates = [
                    GLib.build_filenamev([this.path, 'core', 'realme_t300_controller.py']),
                    GLib.build_filenamev([this.path, 'realme_t300_controller.py']),
                    '/home/jyotiska/Downloads/realme-link-apk/realme-t300-control/core/realme_t300_controller.py'
                ];
                let script = candidates[0];
                for (const p of candidates) {
                    if (GLib.file_test(p, GLib.FileTest.EXISTS)) {
                        script = p;
                        break;
                    }
                }
                GLib.spawn_command_line_async(`python3 "${script}" --set-case-battery ${clamped}`);
            } catch (err) {
                console.error(`[RealmeT300] Failed to update case battery: ${err.message}`);
            }
        };

        saveBtn.connect('clicked', () => {
            applyCaseBattery(caseSpinRow.get_value());
        });
        caseGroup.add(caseSpinRow);

        // Quick Preset Action Row
        const presetRow = new Adw.ActionRow({
            title: _('Quick Presets'),
            subtitle: _('Instantly set common charge levels')
        });
        const presetBox = new Gtk.Box({
            orientation: Gtk.Orientation.HORIZONTAL,
            spacing: 6,
            valign: Gtk.Align.CENTER
        });
        [100, 80, 50, 20].forEach(pct => {
            const btn = new Gtk.Button({ label: `${pct}%` });
            btn.connect('clicked', () => {
                caseSpinRow.set_value(pct);
                applyCaseBattery(pct);
            });
            presetBox.append(btn);
        });
        presetRow.add_suffix(presetBox);
        caseGroup.add(presetRow);

        page.add(caseGroup);

        // --- Monitoring & Polling ---
        const pollGroup = new Adw.PreferencesGroup({
            title: _('Monitoring & Background Polling')
        });

        const pollRow = new Adw.SpinRow({
            title: _('Poll Interval'),
            subtitle: _('Interval in seconds for periodic background updates (3 - 60s)'),
            adjustment: new Gtk.Adjustment({
                lower: 3,
                upper: 60,
                step_increment: 1,
                page_increment: 5,
                page_size: 0,
                value: settings.get_int('poll-interval')
            })
        });
        settings.bind('poll-interval', pollRow, 'value', Gio.SettingsBindFlags.DEFAULT);
        pollGroup.add(pollRow);

        page.add(pollGroup);

        window.add(page);
    }
}
