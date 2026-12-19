# Keep Bluetooth reflection methods if used as fallback
-keepclassmembers class android.bluetooth.BluetoothDevice {
    public android.bluetooth.BluetoothSocket createRfcommSocket(int);
    public android.bluetooth.BluetoothSocket createInsecureRfcommSocket(int);
    public boolean isConnected();
}
-keepattributes *Annotation*
