package fr.eloane.gs.engine.input;

/** Noms des touches, pour les menus. */
public final class KeyNames {

    private static final String[] NAMES = new String[256];

    static {
        NAMES[0x01] = "Esc";
        NAMES[0x02] = "1";
        NAMES[0x03] = "2";
        NAMES[0x04] = "3";
        NAMES[0x05] = "4";
        NAMES[0x06] = "5";
        NAMES[0x07] = "6";
        NAMES[0x08] = "7";
        NAMES[0x09] = "8";
        NAMES[0x0A] = "9";
        NAMES[0x0B] = "0";
        NAMES[0x0C] = "-";
        NAMES[0x0D] = "=";
        NAMES[0x0E] = "Backspace";
        NAMES[0x0F] = "Tab";
        NAMES[0x10] = "Q";
        NAMES[0x11] = "W";
        NAMES[0x12] = "E";
        NAMES[0x13] = "R";
        NAMES[0x14] = "T";
        NAMES[0x15] = "Y";
        NAMES[0x16] = "U";
        NAMES[0x17] = "I";
        NAMES[0x18] = "O";
        NAMES[0x19] = "P";
        NAMES[0x1A] = "[";
        NAMES[0x1B] = "]";
        NAMES[0x1C] = "Enter";
        NAMES[0x1D] = "Left Ctrl";
        NAMES[0x1E] = "A";
        NAMES[0x1F] = "S";
        NAMES[0x20] = "D";
        NAMES[0x21] = "F";
        NAMES[0x22] = "G";
        NAMES[0x23] = "H";
        NAMES[0x24] = "J";
        NAMES[0x25] = "K";
        NAMES[0x26] = "L";
        NAMES[0x27] = ";";
        NAMES[0x28] = "'";
        NAMES[0x29] = "~";
        NAMES[0x2A] = "Left Shift";
        NAMES[0x2B] = "\\";
        NAMES[0x2C] = "Z";
        NAMES[0x2D] = "X";
        NAMES[0x2E] = "C";
        NAMES[0x2F] = "V";
        NAMES[0x30] = "B";
        NAMES[0x31] = "N";
        NAMES[0x32] = "M";
        NAMES[0x33] = ",";
        NAMES[0x34] = ".";
        NAMES[0x35] = "/";
        NAMES[0x36] = "Right Shift";
        NAMES[0x37] = "Numpad *";
        NAMES[0x38] = "Left Alt";
        NAMES[0x39] = "Space";
        NAMES[0x3A] = "Caps Lock";
        NAMES[0x3B] = "F1";
        NAMES[0x3C] = "F2";
        NAMES[0x3D] = "F3";
        NAMES[0x3E] = "F4";
        NAMES[0x3F] = "F5";
        NAMES[0x40] = "F6";
        NAMES[0x41] = "F7";
        NAMES[0x42] = "F8";
        NAMES[0x43] = "F9";
        NAMES[0x44] = "F10";
        NAMES[0x45] = "Num Lock";
        NAMES[0x46] = "Scroll Lock";
        NAMES[0x47] = "7";
        NAMES[0x48] = "8";
        NAMES[0x49] = "9";
        NAMES[0x4A] = "Numpad -";
        NAMES[0x4B] = "4";
        NAMES[0x4C] = "5";
        NAMES[0x4D] = "6";
        NAMES[0x4E] = "Numpad +";
        NAMES[0x4F] = "1";
        NAMES[0x50] = "2";
        NAMES[0x51] = "3";
        NAMES[0x52] = "0";
        NAMES[0x53] = "Numpad .";
        NAMES[0x57] = "F11";
        NAMES[0x58] = "F12";
        NAMES[0x9C] = "Numpad Enter";
        NAMES[0x9D] = "Right Ctrl";
        NAMES[0xB5] = "Numpad /";
        NAMES[0xB8] = "Right Alt";
        NAMES[0xC5] = "Pause";
        NAMES[0xC7] = "Home";
        NAMES[0xC8] = "Up";
        NAMES[0xC9] = "Page Up";
        NAMES[0xCB] = "Left";
        NAMES[0xCD] = "Right";
        NAMES[0xCF] = "End";
        NAMES[0xD0] = "Down";
        NAMES[0xD1] = "Page Down";
        NAMES[0xD2] = "Insert";
        NAMES[0xD3] = "Delete";
        NAMES[0xDB] = "Left Meta";
        NAMES[0xDC] = "Right Meta";
    }

    private KeyNames() {
    }

    public static String getName(int code) {
        String n = code >= 0 && code < NAMES.length ? NAMES[code] : null;
        return n == null ? "Unknown" : n;
    }
}
