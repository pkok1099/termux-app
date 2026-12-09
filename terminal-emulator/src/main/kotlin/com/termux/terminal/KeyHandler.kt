package com.termux.terminal

import android.view.KeyEvent
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_BREAK
import android.view.KeyEvent.KEYCODE_DEL
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import android.view.KeyEvent.KEYCODE_ENTER
import android.view.KeyEvent.KEYCODE_ESCAPE
import android.view.KeyEvent.KEYCODE_F1
import android.view.KeyEvent.KEYCODE_F10
import android.view.KeyEvent.KEYCODE_F11
import android.view.KeyEvent.KEYCODE_F12
import android.view.KeyEvent.KEYCODE_F2
import android.view.KeyEvent.KEYCODE_F3
import android.view.KeyEvent.KEYCODE_F4
import android.view.KeyEvent.KEYCODE_F5
import android.view.KeyEvent.KEYCODE_F6
import android.view.KeyEvent.KEYCODE_F7
import android.view.KeyEvent.KEYCODE_F8
import android.view.KeyEvent.KEYCODE_F9
import android.view.KeyEvent.KEYCODE_FORWARD_DEL
import android.view.KeyEvent.KEYCODE_INSERT
import android.view.KeyEvent.KEYCODE_MOVE_END
import android.view.KeyEvent.KEYCODE_MOVE_HOME
import android.view.KeyEvent.KEYCODE_NUMPAD_0
import android.view.KeyEvent.KEYCODE_NUMPAD_1
import android.view.KeyEvent.KEYCODE_NUMPAD_2
import android.view.KeyEvent.KEYCODE_NUMPAD_3
import android.view.KeyEvent.KEYCODE_NUMPAD_4
import android.view.KeyEvent.KEYCODE_NUMPAD_5
import android.view.KeyEvent.KEYCODE_NUMPAD_6
import android.view.KeyEvent.KEYCODE_NUMPAD_7
import android.view.KeyEvent.KEYCODE_NUMPAD_8
import android.view.KeyEvent.KEYCODE_NUMPAD_9
import android.view.KeyEvent.KEYCODE_NUMPAD_ADD
import android.view.KeyEvent.KEYCODE_NUMPAD_COMMA
import android.view.KeyEvent.KEYCODE_NUMPAD_DIVIDE
import android.view.KeyEvent.KEYCODE_NUMPAD_DOT
import android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
import android.view.KeyEvent.KEYCODE_NUMPAD_EQUALS
import android.view.KeyEvent.KEYCODE_NUMPAD_MULTIPLY
import android.view.KeyEvent.KEYCODE_NUMPAD_SUBTRACT
import android.view.KeyEvent.KEYCODE_NUM_LOCK
import android.view.KeyEvent.KEYCODE_PAGE_DOWN
import android.view.KeyEvent.KEYCODE_PAGE_UP
import android.view.KeyEvent.KEYCODE_SPACE
import android.view.KeyEvent.KEYCODE_SYSRQ
import android.view.KeyEvent.KEYCODE_TAB

object KeyHandler {

    const val KEYMOD_ALT = Int.MIN_VALUE
    const val KEYMOD_CTRL = 0x40000000
    const val KEYMOD_SHIFT = 0x20000000
    const val KEYMOD_NUM_LOCK = 0x10000000

    private val TERMCAP_TO_KEYCODE = HashMap<String, Int>()

    init {
        // terminfo: http://pubs.opengroup.org/onlinepubs/7990989799/xcurses/terminfo.html
        // termcap: http://man7.org/linux/man-pages/man5/termcap.5.html
        TERMCAP_TO_KEYCODE["%i"] = KEYMOD_SHIFT or KEYCODE_DPAD_RIGHT
        TERMCAP_TO_KEYCODE["#2"] = KEYMOD_SHIFT or KEYCODE_MOVE_HOME // Shifted home
        TERMCAP_TO_KEYCODE["#4"] = KEYMOD_SHIFT or KEYCODE_DPAD_LEFT
        TERMCAP_TO_KEYCODE["*7"] = KEYMOD_SHIFT or KEYCODE_MOVE_END // Shifted end key

        TERMCAP_TO_KEYCODE["k1"] = KEYCODE_F1
        TERMCAP_TO_KEYCODE["k2"] = KEYCODE_F2
        TERMCAP_TO_KEYCODE["k3"] = KEYCODE_F3
        TERMCAP_TO_KEYCODE["k4"] = KEYCODE_F4
        TERMCAP_TO_KEYCODE["k5"] = KEYCODE_F5
        TERMCAP_TO_KEYCODE["k6"] = KEYCODE_F6
        TERMCAP_TO_KEYCODE["k7"] = KEYCODE_F7
        TERMCAP_TO_KEYCODE["k8"] = KEYCODE_F8
        TERMCAP_TO_KEYCODE["k9"] = KEYCODE_F9
        TERMCAP_TO_KEYCODE["k;"] = KEYCODE_F10
        TERMCAP_TO_KEYCODE["F1"] = KEYCODE_F11
        TERMCAP_TO_KEYCODE["F2"] = KEYCODE_F12
        TERMCAP_TO_KEYCODE["F3"] = KEYMOD_SHIFT or KEYCODE_F1
        TERMCAP_TO_KEYCODE["F4"] = KEYMOD_SHIFT or KEYCODE_F2
        TERMCAP_TO_KEYCODE["F5"] = KEYMOD_SHIFT or KEYCODE_F3
        TERMCAP_TO_KEYCODE["F6"] = KEYMOD_SHIFT or KEYCODE_F4
        TERMCAP_TO_KEYCODE["F7"] = KEYMOD_SHIFT or KEYCODE_F5
        TERMCAP_TO_KEYCODE["F8"] = KEYMOD_SHIFT or KEYCODE_F6
        TERMCAP_TO_KEYCODE["F9"] = KEYMOD_SHIFT or KEYCODE_F7
        TERMCAP_TO_KEYCODE["FA"] = KEYMOD_SHIFT or KEYCODE_F8
        TERMCAP_TO_KEYCODE["FB"] = KEYMOD_SHIFT or KEYCODE_F9
        TERMCAP_TO_KEYCODE["FC"] = KEYMOD_SHIFT or KEYCODE_F10
        TERMCAP_TO_KEYCODE["FD"] = KEYMOD_SHIFT or KEYCODE_F11
        TERMCAP_TO_KEYCODE["FE"] = KEYMOD_SHIFT or KEYCODE_F12

        TERMCAP_TO_KEYCODE["kb"] = KEYCODE_DEL // backspace key

        TERMCAP_TO_KEYCODE["kd"] = KEYCODE_DPAD_DOWN // terminfo=kcud1, down-arrow key
        TERMCAP_TO_KEYCODE["kh"] = KEYCODE_MOVE_HOME
        TERMCAP_TO_KEYCODE["kl"] = KEYCODE_DPAD_LEFT
        TERMCAP_TO_KEYCODE["kr"] = KEYCODE_DPAD_RIGHT

        // K1=Upper left of keypad:
        // t_K1 <kHome> keypad home key
        // t_K3 <kPageUp> keypad page-up key
        // t_K4 <kEnd> keypad end key
        // t_K5 <kPageDown> keypad page-down key
        TERMCAP_TO_KEYCODE["K1"] = KEYCODE_MOVE_HOME
        TERMCAP_TO_KEYCODE["K3"] = KEYCODE_PAGE_UP
        TERMCAP_TO_KEYCODE["K4"] = KEYCODE_MOVE_END
        TERMCAP_TO_KEYCODE["K5"] = KEYCODE_PAGE_DOWN

        TERMCAP_TO_KEYCODE["ku"] = KEYCODE_DPAD_UP

        TERMCAP_TO_KEYCODE["kB"] = KEYMOD_SHIFT or KEYCODE_TAB // termcap=kB, terminfo=kcbt: Back-tab
        TERMCAP_TO_KEYCODE["kD"] = KEYCODE_FORWARD_DEL // terminfo=kdch1, delete-character key
        TERMCAP_TO_KEYCODE["kDN"] = KEYMOD_SHIFT or KEYCODE_DPAD_DOWN // non-standard shifted arrow down
        TERMCAP_TO_KEYCODE["kF"] = KEYMOD_SHIFT or KEYCODE_DPAD_DOWN // terminfo=kind, scroll-forward key
        TERMCAP_TO_KEYCODE["kI"] = KEYCODE_INSERT
        TERMCAP_TO_KEYCODE["kP"] = KEYCODE_PAGE_UP
        TERMCAP_TO_KEYCODE["kN"] = KEYCODE_PAGE_DOWN
        TERMCAP_TO_KEYCODE["kR"] = KEYMOD_SHIFT or KEYCODE_DPAD_UP // terminfo=kri, scroll-backward key
        TERMCAP_TO_KEYCODE["kUP"] = KEYMOD_SHIFT or KEYCODE_DPAD_UP // non-standard shifted up

        TERMCAP_TO_KEYCODE["@7"] = KEYCODE_MOVE_END
        TERMCAP_TO_KEYCODE["@8"] = KEYCODE_NUMPAD_ENTER
    }

    internal fun getCodeFromTermcap(termcap: String?, cursorKeysApplication: Boolean, keypadApplication: Boolean): String? {
        var keyCodeAndMod = TERMCAP_TO_KEYCODE[termcap] ?: return null
        var keyMod = 0
        if (keyCodeAndMod and KEYMOD_SHIFT != 0) {
            keyMod = keyMod or KEYMOD_SHIFT
            keyCodeAndMod = keyCodeAndMod and KEYMOD_SHIFT.inv()
        }
        if (keyCodeAndMod and KEYMOD_CTRL != 0) {
            keyMod = keyMod or KEYMOD_CTRL
            keyCodeAndMod = keyCodeAndMod and KEYMOD_CTRL.inv()
        }
        if (keyCodeAndMod and KEYMOD_ALT != 0) {
            keyMod = keyMod or KEYMOD_ALT
            keyCodeAndMod = keyCodeAndMod and KEYMOD_ALT.inv()
        }
        if (keyCodeAndMod and KEYMOD_NUM_LOCK != 0) {
            keyMod = keyMod or KEYMOD_NUM_LOCK
            keyCodeAndMod = keyCodeAndMod and KEYMOD_NUM_LOCK.inv()
        }
        return getCode(keyCodeAndMod, keyMod, cursorKeysApplication, keypadApplication)
    }

    fun getCode(keyCode: Int, keyMode: Int, cursorApp: Boolean, keypadApplication: Boolean): String? {
        val numLockOn = keyMode and KEYMOD_NUM_LOCK != 0
        val mode = keyMode and KEYMOD_NUM_LOCK.inv()
        return when (keyCode) {
            KEYCODE_DPAD_CENTER -> "\u000D"

            KEYCODE_DPAD_UP -> if (mode == 0) (if (cursorApp) "\u001BOA" else "\u001B[A") else transformForModifiers("\u001B[1", mode, 'A')
            KEYCODE_DPAD_DOWN -> if (mode == 0) (if (cursorApp) "\u001BOB" else "\u001B[B") else transformForModifiers("\u001B[1", mode, 'B')
            KEYCODE_DPAD_RIGHT -> if (mode == 0) (if (cursorApp) "\u001BOC" else "\u001B[C") else transformForModifiers("\u001B[1", mode, 'C')
            KEYCODE_DPAD_LEFT -> if (mode == 0) (if (cursorApp) "\u001BOD" else "\u001B[D") else transformForModifiers("\u001B[1", mode, 'D')

            KEYCODE_MOVE_HOME -> // Note that KEYCODE_HOME is handled by the system and never delivered to applications.
                // On a Logitech k810 keyboard KEYCODE_MOVE_HOME is sent by FN+LeftArrow.
                if (mode == 0) (if (cursorApp) "\u001BOH" else "\u001B[H") else transformForModifiers("\u001B[1", mode, 'H')
            KEYCODE_MOVE_END -> if (mode == 0) (if (cursorApp) "\u001BOF" else "\u001B[F") else transformForModifiers("\u001B[1", mode, 'F')

            // An xterm can send function keys F1 to F4 in two modes: vt100 compatible or
            // not. Because Vim may not know what the xterm is sending, both types of keys
            // are recognized. The same happens for the <Home> and <End> keys.
            // normal vt100 ~
            // <F1> t_k1 <Esc>[11~ <xF1> <Esc>OP *<xF1>-xterm*
            // <F2> t_k2 <Esc>[12~ <xF2> <Esc>OQ *<xF2>-xterm*
            // <F3> t_k3 <Esc>[13~ <xF3> <Esc>OR *<xF3>-xterm*
            // <F4> t_k4 <Esc>[14~ <xF4> <Esc>OS *<xF4>-xterm*
            // <Home> t_kh <Esc>[7~ <xHome> <Esc>OH *<xHome>-xterm*
            // <End> t_@7 <Esc>[4~ <xEnd> <Esc>OF *<xEnd>-xterm*
            KEYCODE_F1 -> if (mode == 0) "\u001BOP" else transformForModifiers("\u001B[1", mode, 'P')
            KEYCODE_F2 -> if (mode == 0) "\u001BOQ" else transformForModifiers("\u001B[1", mode, 'Q')
            KEYCODE_F3 -> if (mode == 0) "\u001BOR" else transformForModifiers("\u001B[1", mode, 'R')
            KEYCODE_F4 -> if (mode == 0) "\u001BOS" else transformForModifiers("\u001B[1", mode, 'S')
            KEYCODE_F5 -> transformForModifiers("\u001B[15", mode, '~')
            KEYCODE_F6 -> transformForModifiers("\u001B[17", mode, '~')
            KEYCODE_F7 -> transformForModifiers("\u001B[18", mode, '~')
            KEYCODE_F8 -> transformForModifiers("\u001B[19", mode, '~')
            KEYCODE_F9 -> transformForModifiers("\u001B[20", mode, '~')
            KEYCODE_F10 -> transformForModifiers("\u001B[21", mode, '~')
            KEYCODE_F11 -> transformForModifiers("\u001B[23", mode, '~')
            KEYCODE_F12 -> transformForModifiers("\u001B[24", mode, '~')

            KEYCODE_SYSRQ -> "\u001B[32~" // Sys Request / Print

            // Is this Scroll lock? case Cancel: return "\033[33~";
            KEYCODE_BREAK -> "\u001B[34~" // Pause/Break

            KEYCODE_ESCAPE, KEYCODE_BACK -> "\u001B"

            KEYCODE_INSERT -> transformForModifiers("\u001B[2", mode, '~')
            KEYCODE_FORWARD_DEL -> transformForModifiers("\u001B[3", mode, '~')

            KEYCODE_PAGE_UP -> transformForModifiers("\u001B[5", mode, '~')
            KEYCODE_PAGE_DOWN -> transformForModifiers("\u001B[6", mode, '~')
            KEYCODE_DEL -> {
                val prefix = if (mode and KEYMOD_ALT == 0) "" else "\u001B"
                // Just do what xterm and gnome-terminal does:
                prefix + if (mode and KEYMOD_CTRL == 0) "\u007F" else "\u0008"
            }
            KEYCODE_NUM_LOCK -> if (keypadApplication) "\u001BOP" else null
            KEYCODE_SPACE -> // If ctrl is not down, return null so that it goes through normal input processing (which may e.g. cause a
                // combining accent to be written):
                if (mode and KEYMOD_CTRL == 0) null else "\u0000"
            KEYCODE_TAB -> // This is back-tab when shifted:
                if (mode and KEYMOD_SHIFT == 0) "\u0009" else "\u001B[Z"
            KEYCODE_ENTER -> if (mode and KEYMOD_ALT == 0) "\r" else "\u001B\r"

            KEYCODE_NUMPAD_ENTER -> if (keypadApplication) transformForModifiers("\u001BO", mode, 'M') else "\n"
            KEYCODE_NUMPAD_MULTIPLY -> if (keypadApplication) transformForModifiers("\u001BO", mode, 'j') else "*"
            KEYCODE_NUMPAD_ADD -> if (keypadApplication) transformForModifiers("\u001BO", mode, 'k') else "+"
            KEYCODE_NUMPAD_COMMA -> ","
            KEYCODE_NUMPAD_DOT -> if (numLockOn) {
                if (keypadApplication) "\u001BOn" else "."
            } else {
                // DELETE
                transformForModifiers("\u001B[3", mode, '~')
            }
            KEYCODE_NUMPAD_SUBTRACT -> if (keypadApplication) transformForModifiers("\u001BO", mode, 'm') else "-"
            KEYCODE_NUMPAD_DIVIDE -> if (keypadApplication) transformForModifiers("\u001BO", mode, 'o') else "/"
            KEYCODE_NUMPAD_0 -> if (numLockOn) {
                if (keypadApplication) transformForModifiers("\u001BO", mode, 'p') else "0"
            } else {
                // INSERT
                transformForModifiers("\u001B[2", mode, '~')
            }
            KEYCODE_NUMPAD_1 -> if (numLockOn) {
                if (keypadApplication) transformForModifiers("\u001BO", mode, 'q') else "1"
            } else {
                // END
                if (mode == 0) (if (cursorApp) "\u001BOF" else "\u001B[F") else transformForModifiers("\u001B[1", mode, 'F')
            }
            KEYCODE_NUMPAD_2 -> if (numLockOn) {
                if (keypadApplication) transformForModifiers("\u001BO", mode, 'r') else "2"
            } else {
                // DOWN
                if (mode == 0) (if (cursorApp) "\u001BOB" else "\u001B[B") else transformForModifiers("\u001B[1", mode, 'B')
            }
            KEYCODE_NUMPAD_3 -> if (numLockOn) {
                if (keypadApplication) transformForModifiers("\u001BO", mode, 's') else "3"
            } else {
                // PGDN
                "\u001B[6~"
            }
            KEYCODE_NUMPAD_4 -> if (numLockOn) {
                if (keypadApplication) transformForModifiers("\u001BO", mode, 't') else "4"
            } else {
                // LEFT
                if (mode == 0) (if (cursorApp) "\u001BOD" else "\u001B[D") else transformForModifiers("\u001B[1", mode, 'D')
            }
            KEYCODE_NUMPAD_5 -> if (keypadApplication) transformForModifiers("\u001BO", mode, 'u') else "5"
            KEYCODE_NUMPAD_6 -> if (numLockOn) {
                if (keypadApplication) transformForModifiers("\u001BO", mode, 'v') else "6"
            } else {
                // RIGHT
                if (mode == 0) (if (cursorApp) "\u001BOC" else "\u001B[C") else transformForModifiers("\u001B[1", mode, 'C')
            }
            KEYCODE_NUMPAD_7 -> if (numLockOn) {
                if (keypadApplication) transformForModifiers("\u001BO", mode, 'w') else "7"
            } else {
                // HOME
                if (mode == 0) (if (cursorApp) "\u001BOH" else "\u001B[H") else transformForModifiers("\u001B[1", mode, 'H')
            }
            KEYCODE_NUMPAD_8 -> if (numLockOn) {
                if (keypadApplication) transformForModifiers("\u001BO", mode, 'x') else "8"
            } else {
                // UP
                if (mode == 0) (if (cursorApp) "\u001BOA" else "\u001B[A") else transformForModifiers("\u001B[1", mode, 'A')
            }
            KEYCODE_NUMPAD_9 -> if (numLockOn) {
                if (keypadApplication) transformForModifiers("\u001BO", mode, 'y') else "9"
            } else {
                // PGUP
                "\u001B[5~"
            }
            KEYCODE_NUMPAD_EQUALS -> if (keypadApplication) transformForModifiers("\u001BO", mode, 'X') else "="
            else -> null
        }
    }

    private fun transformForModifiers(start: String, keymod: Int, lastChar: Char): String {
        val modifier = when (keymod) {
            KEYMOD_SHIFT -> 2
            KEYMOD_ALT -> 3
            KEYMOD_SHIFT or KEYMOD_ALT -> 4
            KEYMOD_CTRL -> 5
            KEYMOD_SHIFT or KEYMOD_CTRL -> 6
            KEYMOD_ALT or KEYMOD_CTRL -> 7
            KEYMOD_SHIFT or KEYMOD_ALT or KEYMOD_CTRL -> 8
            else -> return start + lastChar
        }
        return start + (";" + modifier) + lastChar
    }
}
