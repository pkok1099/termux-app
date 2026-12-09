package com.termux.app

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.view.ContextMenu
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ListView
import android.widget.RelativeLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.drawerlayout.widget.DrawerLayout
import androidx.viewpager.widget.ViewPager
import com.termux.R
import com.termux.app.activities.HelpActivity
import com.termux.app.activities.SettingsActivity
import com.termux.app.api.file.FileReceiverActivity
import com.termux.app.terminal.TermuxActivityRootView
import com.termux.app.terminal.TermuxSessionsListViewController
import com.termux.app.terminal.TermuxTerminalSessionActivityClient
import com.termux.app.terminal.TermuxTerminalViewClient
import com.termux.app.terminal.io.TerminalToolbarViewPager
import com.termux.app.terminal.io.TermuxTerminalExtraKeys
import com.termux.shared.activity.ActivityUtils
import com.termux.shared.activity.media.AppCompatActivityUtils
import com.termux.shared.android.PermissionUtils
import com.termux.shared.activities.ReportActivity
import com.termux.shared.data.DataUtils
import com.termux.shared.data.IntentUtils
import com.termux.shared.logger.Logger
import com.termux.shared.termux.TermuxConstants
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY
import com.termux.shared.termux.TermuxUtils
import com.termux.shared.termux.crash.TermuxCrashUtils
import com.termux.shared.termux.extrakeys.ExtraKeysView
import com.termux.shared.termux.interact.TextInputDialogUtils
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties
import com.termux.shared.termux.theme.TermuxThemeUtils
import com.termux.shared.theme.NightMode
import com.termux.shared.view.ViewUtils
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import java.util.Arrays

/**
 * A terminal emulator activity.
 *
 *
 * See
 * <ul>
 * <li>http://www.mongrel-phones.com.au/default/how_to_make_a_local_service_and_bind_to_it_in_android</li>
 * <li>https://code.google.com/p/android/issues/detail?id=6426</li>
 * </ul>
 * about memory leaks.
 */
class TermuxActivity : AppCompatActivity(), ServiceConnection {

    /**
     * The connection to the [TermuxService]. Requested in [onCreate] with a call to
     * bindService, and obtained and stored in
     * [onServiceConnected].
     */
    var mTermuxService: TermuxService? = null

    /**
     * The [TerminalView] shown in [TermuxActivity] that displays the terminal.
     */
    var mTerminalView: TerminalView? = null

    /**
     * The TerminalViewClient interface implementation to allow for communication between
     * [TerminalView] and [TermuxActivity].
     */
    var mTermuxTerminalViewClient: TermuxTerminalViewClient? = null

    /**
     * The TerminalSessionClient interface implementation to allow for communication between
     * [TerminalSession] and [TermuxActivity].
     */
    var mTermuxTerminalSessionActivityClient: TermuxTerminalSessionActivityClient? = null

    /**
     * Termux app shared preferences manager.
     */
    private var mPreferences: TermuxAppSharedPreferences? = null

    /**
     * Termux app SharedProperties loaded from termux.properties
     */
    private var mProperties: TermuxAppSharedProperties? = null

    /**
     * The root view of the [TermuxActivity].
     */
    var mTermuxActivityRootView: TermuxActivityRootView? = null

    /**
     * The space at the bottom of mTermuxActivityRootView of the [TermuxActivity].
     */
    var mTermuxActivityBottomSpaceView: View? = null

    /**
     * The terminal extra keys view.
     */
    var mExtraKeysView: ExtraKeysView? = null

    /**
     * The client for the mExtraKeysView.
     */
    var mTermuxTerminalExtraKeys: TermuxTerminalExtraKeys? = null

    /**
     * The termux sessions list controller.
     */
    var mTermuxSessionListViewController: TermuxSessionsListViewController? = null

    /**
     * The [TermuxActivity] broadcast receiver for various things like terminal style configuration changes.
     */
    private val mTermuxActivityBroadcastReceiver: BroadcastReceiver = TermuxActivityBroadcastReceiver()

    /**
     * The last toast shown, used cancel current toast before showing new in [showToast].
     */
    var mLastToast: Toast? = null

    /**
     * If between onResume() and onStop(). Note that only one session is in the foreground of the terminal view at the
     * time, so if the session causing a change is not in the foreground it should probably be treated as background.
     */
    private var mIsVisible = false

    /**
     * If onResume() was called after onCreate().
     */
    private var mIsOnResumeAfterOnCreate = false

    /**
     * If activity was restarted like due to call to [recreate] after receiving
     * TERMUX_ACTIVITY.ACTION_RELOAD_STYLE, system dark night mode was changed or activity
     * was killed by android.
     */
    private var mIsActivityRecreated = false

    /**
     * The [TermuxActivity] is in an invalid state and must not be run.
     */
    private var mIsInvalidState = false

    private var mNavBarHeight = 0

    private var mTerminalToolbarDefaultHeight: Float = 0f


    override fun onCreate(savedInstanceState: Bundle?) {
        Logger.logDebug(LOG_TAG, "onCreate")
        mIsOnResumeAfterOnCreate = true

        if (savedInstanceState != null)
            mIsActivityRecreated = savedInstanceState.getBoolean(ARG_ACTIVITY_RECREATED, false)

        // Delete ReportInfo serialized object files from cache older than 14 days
        ReportActivity.deleteReportInfoFilesOlderThanXDays(this, 14, false)

        // Load Termux app SharedProperties from disk
        mProperties = TermuxAppSharedProperties.getProperties()!!
        reloadProperties()

        setActivityTheme()

        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_termux)

        // Load termux shared preferences
        // This will also fail if TermuxConstants.TERMUX_PACKAGE_NAME does not equal applicationId
        mPreferences = TermuxAppSharedPreferences.build(this, true)
        if (mPreferences == null) {
            // An AlertDialog should have shown to kill the app, so we don't continue running activity code
            mIsInvalidState = true
            return
        }

        setMargins()

        mTermuxActivityRootView = findViewById(R.id.activity_termux_root_view)
        mTermuxActivityRootView!!.setActivity(this)
        mTermuxActivityBottomSpaceView = findViewById(R.id.activity_termux_bottom_space_view)
        mTermuxActivityRootView!!.setOnApplyWindowInsetsListener(TermuxActivityRootView.WindowInsetsListener())

        val content = findViewById<View>(android.R.id.content)
        content.setOnApplyWindowInsetsListener { _, insets ->
            mNavBarHeight = insets.systemWindowInsetBottom
            insets
        }

        if (mProperties!!.isUsingFullScreen()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        }

        setTermuxTerminalViewAndClients()

        setTerminalToolbarView(savedInstanceState)

        setSettingsButtonView()

        setNewSessionButtonView()

        setToggleKeyboardView()

        registerForContextMenu(mTerminalView)

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this)

        try {
            // Start the TermuxService and make it run regardless of who is bound to it
            val serviceIntent = Intent(this, TermuxService::class.java)
            startService(serviceIntent)

            // Attempt to bind to the service, this will call the onServiceConnected callback if it succeeds.
            if (!bindService(serviceIntent, this, 0))
                throw RuntimeException("bindService() failed")
        } catch (e: Exception) {
            Logger.logStackTraceWithMessage(LOG_TAG, "TermuxActivity failed to start TermuxService", e)
            Logger.showToast(this,
                getString(if (e.message != null && e.message!!.contains("app is in background"))
                    R.string.error_termux_service_start_failed_bg else R.string.error_termux_service_start_failed_general),
                true)
            mIsInvalidState = true
            return
        }

        // Send the TermuxConstants.BROADCAST_TERMUX_OPENED broadcast to notify apps that Termux
        // app has been opened.
        TermuxUtils.sendTermuxOpenedBroadcast(this)
    }

    override fun onStart() {
        super.onStart()

        Logger.logDebug(LOG_TAG, "onStart")

        if (mIsInvalidState) return

        mIsVisible = true

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient!!.onStart()

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient!!.onStart()

        if (mPreferences!!.isTerminalMarginAdjustmentEnabled())
            addTermuxActivityRootViewGlobalLayoutListener()

        registerTermuxActivityBroadcastReceiver()
    }

    override fun onResume() {
        super.onResume()

        Logger.logVerbose(LOG_TAG, "onResume")

        if (mIsInvalidState) return

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient!!.onResume()

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient!!.onResume()

        // Check if a crash happened on last run of the app or if a plugin crashed and show a
        // notification with the crash details if it did
        TermuxCrashUtils.notifyAppCrashFromCrashLogFile(this, LOG_TAG)

        mIsOnResumeAfterOnCreate = false
    }

    override fun onStop() {
        super.onStop()

        Logger.logDebug(LOG_TAG, "onStop")

        if (mIsInvalidState) return

        mIsVisible = false

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient!!.onStop()

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient!!.onStop()

        removeTermuxActivityRootViewGlobalLayoutListener()

        unregisterTermuxActivityBroadcastReceiver()
        getDrawer().closeDrawers()
    }

    override fun onDestroy() {
        super.onDestroy()

        Logger.logDebug(LOG_TAG, "onDestroy")

        if (mIsInvalidState) return

        if (mTermuxService != null) {
            // Do not leave service and session clients with references to activity.
            mTermuxService!!.unsetTermuxTerminalSessionClient()
            mTermuxService = null
        }

        try {
            unbindService(this)
        } catch (e: Exception) {
            // ignore.
        }
    }

    override fun onSaveInstanceState(savedInstanceState: Bundle) {
        Logger.logVerbose(LOG_TAG, "onSaveInstanceState")

        super.onSaveInstanceState(savedInstanceState)
        saveTerminalToolbarTextInput(savedInstanceState)
        savedInstanceState.putBoolean(ARG_ACTIVITY_RECREATED, true)
    }


    /**
     * Part of the ServiceConnection interface. The service is bound with
     * bindService in [onCreate] which will cause a call to this
     * callback method.
     */
    override fun onServiceConnected(componentName: ComponentName, service: IBinder) {
        Logger.logDebug(LOG_TAG, "onServiceConnected")

        mTermuxService = (service as TermuxService.LocalBinder).service

        setTermuxSessionsListView()

        val intent = getIntent()
        setIntent(null)

        val mTermuxService = this.mTermuxService!!
        if (mTermuxService.isTermuxSessionsEmpty()) {
            if (mIsVisible) {
                TermuxInstaller.setupBootstrapIfNeeded(this@TermuxActivity) {
                    if (this@TermuxActivity.mTermuxService == null) return@setupBootstrapIfNeeded // Activity might have been destroyed.
                    try {
                        var launchFailsafe = false
                        if (intent != null && intent.getExtras() != null) {
                            launchFailsafe = intent.getExtras()!!.getBoolean(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false)
                        }
                        this@TermuxActivity.mTermuxTerminalSessionActivityClient!!.addNewSession(launchFailsafe, null)
                    } catch (e: WindowManager.BadTokenException) {
                        // Activity finished - ignore.
                    }
                }
            } else {
                // The service connected while not in foreground - just bail out.
                finishActivityIfNotFinishing()
            }
        } else {
            // If termux was started from launcher "New session" shortcut and activity is recreated,
            // then the original intent will be re-delivered, resulting in a new session being re-added
            // each time.
            if (!mIsActivityRecreated && intent != null && Intent.ACTION_RUN == intent.getAction()) {
                // Android 7.1 app shortcut from res/xml/shortcuts.xml.
                val isFailSafe = intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false)
                this.mTermuxTerminalSessionActivityClient!!.addNewSession(isFailSafe, null)
            } else {
                this.mTermuxTerminalSessionActivityClient!!.setCurrentSession(this.mTermuxTerminalSessionActivityClient!!.getCurrentStoredSessionOrLast())
            }
        }

        // Update the TerminalSession and TerminalEmulator clients.
        mTermuxService.setTermuxTerminalSessionClient(this.mTermuxTerminalSessionActivityClient!!)
    }

    override fun onServiceDisconnected(name: ComponentName) {
        Logger.logDebug(LOG_TAG, "onServiceDisconnected")

        // Respect being stopped from the TermuxService notification action.
        finishActivityIfNotFinishing()
    }


    private fun reloadProperties() {
        mProperties!!.loadTermuxPropertiesFromDisk()

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient!!.onReloadProperties()
    }


    private fun setActivityTheme() {
        // Update NightMode.APP_NIGHT_MODE
        TermuxThemeUtils.setAppNightMode(mProperties!!.getNightMode())

        // Set activity night mode. If NightMode.SYSTEM is set, then android will automatically
        // trigger recreation of activity when uiMode/dark mode configuration is changed so that
        // day or night theme takes affect.
        AppCompatActivityUtils.setNightMode(this, NightMode.getAppNightMode().getName(), true)
    }

    private fun setMargins() {
        val relativeLayout = findViewById<RelativeLayout>(R.id.activity_termux_root_relative_layout)
        val marginHorizontal = mProperties!!.getTerminalMarginHorizontal()
        val marginVertical = mProperties!!.getTerminalMarginVertical()
        ViewUtils.setLayoutMarginsInDp(relativeLayout, marginHorizontal, marginVertical, marginHorizontal, marginVertical)
    }


    fun addTermuxActivityRootViewGlobalLayoutListener() {
        getTermuxActivityRootView().getViewTreeObserver().addOnGlobalLayoutListener(getTermuxActivityRootView())
    }

    fun removeTermuxActivityRootViewGlobalLayoutListener() {
        if (getTermuxActivityRootView() != null)
            getTermuxActivityRootView().getViewTreeObserver().removeOnGlobalLayoutListener(getTermuxActivityRootView())
    }


    private fun setTermuxTerminalViewAndClients() {
        // Set termux terminal view and session clients
        mTermuxTerminalSessionActivityClient = TermuxTerminalSessionActivityClient(this)
        mTermuxTerminalViewClient = TermuxTerminalViewClient(this, mTermuxTerminalSessionActivityClient!!)

        // Set termux terminal view
        mTerminalView = findViewById(R.id.terminal_view)
        mTerminalView!!.setTerminalViewClient(mTermuxTerminalViewClient)

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient!!.onCreate()

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient!!.onCreate()
    }

    private fun setTermuxSessionsListView() {
        val termuxSessionsListView = findViewById<ListView>(R.id.terminal_sessions_list)
        mTermuxSessionListViewController = TermuxSessionsListViewController(this, java.util.ArrayList(mTermuxService!!.getTermuxSessions()))
        termuxSessionsListView.setAdapter(mTermuxSessionListViewController)
        termuxSessionsListView.setOnItemClickListener(mTermuxSessionListViewController)
        termuxSessionsListView.setOnItemLongClickListener(mTermuxSessionListViewController)
    }


    private fun setTerminalToolbarView(savedInstanceState: Bundle?) {
        mTermuxTerminalExtraKeys = TermuxTerminalExtraKeys(this, mTerminalView!!,
            mTermuxTerminalViewClient, mTermuxTerminalSessionActivityClient)

        val terminalToolbarViewPager = getTerminalToolbarViewPager()!!
        if (mPreferences!!.shouldShowTerminalToolbar()) terminalToolbarViewPager.setVisibility(View.VISIBLE)

        val layoutParams = terminalToolbarViewPager.getLayoutParams()
        mTerminalToolbarDefaultHeight = layoutParams.height.toFloat()

        setTerminalToolbarHeight()

        var savedTextInput: String? = null
        if (savedInstanceState != null)
            savedTextInput = savedInstanceState.getString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT)

        terminalToolbarViewPager.setAdapter(TerminalToolbarViewPager.PageAdapter(this, savedTextInput))
        terminalToolbarViewPager.addOnPageChangeListener(TerminalToolbarViewPager.OnPageChangeListener(this, terminalToolbarViewPager!!))
    }

    private fun setTerminalToolbarHeight() {
        val terminalToolbarViewPager = getTerminalToolbarViewPager() ?: return

        val layoutParams = terminalToolbarViewPager.getLayoutParams()
        layoutParams.height = Math.round(mTerminalToolbarDefaultHeight *
            (if (mTermuxTerminalExtraKeys!!.getExtraKeysInfo() == null) 0 else mTermuxTerminalExtraKeys!!.getExtraKeysInfo()!!.getMatrix().size) *
            mProperties!!.getTerminalToolbarHeightScaleFactor())
        terminalToolbarViewPager.setLayoutParams(layoutParams)
    }

    fun toggleTerminalToolbar() {
        val terminalToolbarViewPager = getTerminalToolbarViewPager() ?: return

        val showNow = mPreferences!!.toogleShowTerminalToolbar()
        Logger.showToast(this, (if (showNow) getString(R.string.msg_enabling_terminal_toolbar) else getString(R.string.msg_disabling_terminal_toolbar)), true)
        terminalToolbarViewPager.setVisibility(if (showNow) View.VISIBLE else View.GONE)
        if (showNow && isTerminalToolbarTextInputViewSelected()) {
            // Focus the text input view if just revealed.
            findViewById<View>(R.id.terminal_toolbar_text_input).requestFocus()
        }
    }

    private fun saveTerminalToolbarTextInput(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) return

        val textInputView = findViewById<EditText>(R.id.terminal_toolbar_text_input)
        if (textInputView != null) {
            val textInput = textInputView.getText().toString()
            if (!textInput.isEmpty()) savedInstanceState.putString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT, textInput)
        }
    }


    private fun setSettingsButtonView() {
        val settingsButton = findViewById<ImageButton>(R.id.settings_button)
        settingsButton.setOnClickListener {
            ActivityUtils.startActivity(this@TermuxActivity, Intent(this@TermuxActivity, SettingsActivity::class.java))
        }
    }

    private fun setNewSessionButtonView() {
        val newSessionButton = findViewById<View>(R.id.new_session_button)
        newSessionButton.setOnClickListener { mTermuxTerminalSessionActivityClient!!.addNewSession(false, null) }
        newSessionButton.setOnLongClickListener {
            TextInputDialogUtils.textInput(this@TermuxActivity, R.string.title_create_named_session, null,
                R.string.action_create_named_session_confirm, object : TextInputDialogUtils.TextSetListener {
                    override fun onTextSet(text: String) {
                        mTermuxTerminalSessionActivityClient!!.addNewSession(false, text)
                    }
                },
                R.string.action_new_session_failsafe, object : TextInputDialogUtils.TextSetListener {
                    override fun onTextSet(text: String) {
                        mTermuxTerminalSessionActivityClient!!.addNewSession(true, text)
                    }
                },
                -1, null, null)
            true
        }
    }

    private fun setToggleKeyboardView() {
        findViewById<View>(R.id.toggle_keyboard_button).setOnClickListener {
            mTermuxTerminalViewClient!!.onToggleSoftKeyboardRequest()
            getDrawer().closeDrawers()
        }

        findViewById<View>(R.id.toggle_keyboard_button).setOnLongClickListener {
            toggleTerminalToolbar()
            true
        }
    }


    @SuppressLint("RtlHardcoded")
    override fun onBackPressed() {
        if (getDrawer().isDrawerOpen(Gravity.LEFT)) {
            getDrawer().closeDrawers()
        } else {
            finishActivityIfNotFinishing()
        }
    }

    fun finishActivityIfNotFinishing() {
        // prevent duplicate calls to finish() if called from multiple places
        if (!this.isFinishing()) {
            finish()
        }
    }

    /** Show a toast and dismiss the last one if still visible. */
    fun showToast(text: String?, longDuration: Boolean) {
        if (text == null || text.isEmpty()) return
        if (mLastToast != null) mLastToast!!.cancel()
        mLastToast = Toast.makeText(this@TermuxActivity, text, if (longDuration) Toast.LENGTH_LONG else Toast.LENGTH_SHORT)
        mLastToast!!.setGravity(Gravity.TOP, 0, 0)
        mLastToast!!.show()
    }


    override fun onCreateContextMenu(menu: ContextMenu, v: View, menuInfo: ContextMenu.ContextMenuInfo?) {
        val currentSession = getCurrentSession() ?: return

        val autoFillEnabled = mTerminalView!!.isAutoFillEnabled()

        menu.add(Menu.NONE, CONTEXT_MENU_SELECT_URL_ID, Menu.NONE, R.string.action_select_url)
        menu.add(Menu.NONE, CONTEXT_MENU_SHARE_TRANSCRIPT_ID, Menu.NONE, R.string.action_share_transcript)
        if (!DataUtils.isNullOrEmpty(mTerminalView!!.getStoredSelectedText()))
            menu.add(Menu.NONE, CONTEXT_MENU_SHARE_SELECTED_TEXT, Menu.NONE, R.string.action_share_selected_text)
        if (autoFillEnabled)
            menu.add(Menu.NONE, CONTEXT_MENU_AUTOFILL_USERNAME, Menu.NONE, R.string.action_autofill_username)
        if (autoFillEnabled)
            menu.add(Menu.NONE, CONTEXT_MENU_AUTOFILL_PASSWORD, Menu.NONE, R.string.action_autofill_password)
        menu.add(Menu.NONE, CONTEXT_MENU_RESET_TERMINAL_ID, Menu.NONE, R.string.action_reset_terminal)
        menu.add(Menu.NONE, CONTEXT_MENU_KILL_PROCESS_ID, Menu.NONE, getResources().getString(R.string.action_kill_process, getCurrentSession()!!.getPid())).setEnabled(currentSession.isRunning())
        menu.add(Menu.NONE, CONTEXT_MENU_STYLING_ID, Menu.NONE, R.string.action_style_terminal)
        menu.add(Menu.NONE, CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON, Menu.NONE, R.string.action_toggle_keep_screen_on).setCheckable(true).setChecked(mPreferences!!.shouldKeepScreenOn())
        menu.add(Menu.NONE, CONTEXT_MENU_HELP_ID, Menu.NONE, R.string.action_open_help)
        menu.add(Menu.NONE, CONTEXT_MENU_SETTINGS_ID, Menu.NONE, R.string.action_open_settings)
        menu.add(Menu.NONE, CONTEXT_MENU_REPORT_ID, Menu.NONE, R.string.action_report_issue)
    }

    /** Hook system menu to show context menu instead. */
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        mTerminalView!!.showContextMenu()
        return false
    }

    override fun onContextItemSelected(item: MenuItem): Boolean {
        val session = getCurrentSession()

        when (item.getItemId()) {
            CONTEXT_MENU_SELECT_URL_ID -> {
                mTermuxTerminalViewClient!!.showUrlSelection()
                return true
            }
            CONTEXT_MENU_SHARE_TRANSCRIPT_ID -> {
                mTermuxTerminalViewClient!!.shareSessionTranscript()
                return true
            }
            CONTEXT_MENU_SHARE_SELECTED_TEXT -> {
                mTermuxTerminalViewClient!!.shareSelectedText()
                return true
            }
            CONTEXT_MENU_AUTOFILL_USERNAME -> {
                mTerminalView!!.requestAutoFillUsername()
                return true
            }
            CONTEXT_MENU_AUTOFILL_PASSWORD -> {
                mTerminalView!!.requestAutoFillPassword()
                return true
            }
            CONTEXT_MENU_RESET_TERMINAL_ID -> {
                onResetTerminalSession(session)
                return true
            }
            CONTEXT_MENU_KILL_PROCESS_ID -> {
                showKillSessionDialog(session)
                return true
            }
            CONTEXT_MENU_STYLING_ID -> {
                showStylingDialog()
                return true
            }
            CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON -> {
                toggleKeepScreenOn()
                return true
            }
            CONTEXT_MENU_HELP_ID -> {
                ActivityUtils.startActivity(this, Intent(this, HelpActivity::class.java))
                return true
            }
            CONTEXT_MENU_SETTINGS_ID -> {
                ActivityUtils.startActivity(this, Intent(this, SettingsActivity::class.java))
                return true
            }
            CONTEXT_MENU_REPORT_ID -> {
                mTermuxTerminalViewClient!!.reportIssueFromTranscript()
                return true
            }
            else -> return super.onContextItemSelected(item)
        }
    }

    override fun onContextMenuClosed(menu: Menu) {
        super.onContextMenuClosed(menu)
        // onContextMenuClosed() is triggered twice if back button is pressed to dismiss instead of tap for some reason
        mTerminalView!!.onContextMenuClosed(menu)
    }

    private fun showKillSessionDialog(session: TerminalSession?) {
        if (session == null) return

        val b = AlertDialog.Builder(this)
        b.setIcon(android.R.drawable.ic_dialog_alert)
        b.setMessage(R.string.title_confirm_kill_process)
        b.setPositiveButton(android.R.string.yes) { dialog, _ ->
            dialog.dismiss()
            session.finishIfRunning()
        }
        b.setNegativeButton(android.R.string.no, null)
        b.show()
    }

    private fun onResetTerminalSession(session: TerminalSession?) {
        if (session != null) {
            session.reset()
            showToast(getResources().getString(R.string.msg_terminal_reset), true)

            if (mTermuxTerminalSessionActivityClient != null)
                mTermuxTerminalSessionActivityClient!!.onResetTerminalSession()
        }
    }

    private fun showStylingDialog() {
        val stylingIntent = Intent()
        stylingIntent.setClassName(TermuxConstants.TERMUX_STYLING_PACKAGE_NAME, TermuxConstants.TERMUX_STYLING_APP.TERMUX_STYLING_ACTIVITY_NAME)
        try {
            startActivity(stylingIntent)
        } catch (e: Exception) {
            // The startActivity() call is not documented to throw IllegalArgumentException.
            // However, crash reporting shows that it sometimes does, so catch it here.
            AlertDialog.Builder(this).setMessage(getString(R.string.error_styling_not_installed))
                .setPositiveButton(R.string.action_styling_install) { _, _ ->
                    ActivityUtils.startActivity(this, Intent(Intent.ACTION_VIEW, Uri.parse(TermuxConstants.TERMUX_STYLING_FDROID_PACKAGE_URL)))
                }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
    }

    private fun toggleKeepScreenOn() {
        if (mTerminalView!!.getKeepScreenOn()) {
            mTerminalView!!.setKeepScreenOn(false)
            mPreferences!!.setKeepScreenOn(false)
        } else {
            mTerminalView!!.setKeepScreenOn(true)
            mPreferences!!.setKeepScreenOn(true)
        }
    }


    /**
     * For processes to access primary external storage (/sdcard, /storage/emulated/0, ~/storage/shared),
     * termux needs to be granted legacy WRITE_EXTERNAL_STORAGE or MANAGE_EXTERNAL_STORAGE permissions
     * if targeting targetSdkVersion 30 (android 11) and running on sdk 30 (android 11) and higher.
     */
    fun requestStoragePermission(isPermissionCallback: Boolean) {
        Thread {
            // Do not ask for permission again
            val requestCode = if (isPermissionCallback) -1 else PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION

            // If permission is granted, then also setup storage symlinks.
            if (PermissionUtils.checkAndRequestLegacyOrManageExternalStoragePermission(
                    this@TermuxActivity, requestCode, !isPermissionCallback)) {
                if (isPermissionCallback)
                    Logger.logInfoAndShowToast(this@TermuxActivity, LOG_TAG,
                        getString(com.termux.shared.R.string.msg_storage_permission_granted_on_request))

                TermuxInstaller.setupStorageSymlinks(this@TermuxActivity)
            } else {
                if (isPermissionCallback)
                    Logger.logInfoAndShowToast(this@TermuxActivity, LOG_TAG,
                        getString(com.termux.shared.R.string.msg_storage_permission_not_granted_on_request))
            }
        }.start()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        Logger.logVerbose(LOG_TAG, "onActivityResult: requestCode: $requestCode, resultCode: $resultCode, data: " + IntentUtils.getIntentString(data))
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Logger.logVerbose(LOG_TAG, "onRequestPermissionsResult: requestCode: $requestCode, permissions: " + Arrays.toString(permissions) + ", grantResults: " + Arrays.toString(grantResults))
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true)
        }
    }


    fun getNavBarHeight(): Int {
        return mNavBarHeight
    }

    fun getTermuxActivityRootView(): TermuxActivityRootView {
        return mTermuxActivityRootView!!
    }

    fun getTermuxActivityBottomSpaceView(): View? {
        return mTermuxActivityBottomSpaceView
    }

    fun getExtraKeysView(): ExtraKeysView? {
        return mExtraKeysView
    }

    fun getTermuxTerminalExtraKeys(): TermuxTerminalExtraKeys {
        return mTermuxTerminalExtraKeys!!
    }

    fun setExtraKeysView(extraKeysView: ExtraKeysView?) {
        mExtraKeysView = extraKeysView
    }

    fun getDrawer(): DrawerLayout {
        return findViewById<DrawerLayout>(R.id.drawer_layout)
    }


    fun getTerminalToolbarViewPager(): ViewPager? {
        return findViewById<ViewPager>(R.id.terminal_toolbar_view_pager)
    }

    fun getTerminalToolbarDefaultHeight(): Float {
        return mTerminalToolbarDefaultHeight
    }

    fun isTerminalViewSelected(): Boolean {
        return getTerminalToolbarViewPager()!!.getCurrentItem() == 0
    }

    fun isTerminalToolbarTextInputViewSelected(): Boolean {
        return getTerminalToolbarViewPager()!!.getCurrentItem() == 1
    }


    fun termuxSessionListNotifyUpdated() {
        mTermuxSessionListViewController!!.notifyDataSetChanged()
    }

    fun isVisible(): Boolean {
        return mIsVisible
    }

    fun isOnResumeAfterOnCreate(): Boolean {
        return mIsOnResumeAfterOnCreate
    }

    fun isActivityRecreated(): Boolean {
        return mIsActivityRecreated
    }


    fun getTermuxService(): TermuxService? {
        return mTermuxService
    }

    fun getTerminalView(): TerminalView {
        return mTerminalView!!
    }

    fun getTermuxTerminalViewClient(): TermuxTerminalViewClient? {
        return mTermuxTerminalViewClient
    }

    fun getTermuxTerminalSessionClient(): TermuxTerminalSessionActivityClient? {
        return mTermuxTerminalSessionActivityClient
    }

    fun getCurrentSession(): TerminalSession? {
        return if (mTerminalView != null)
            mTerminalView!!.getCurrentSession()
        else
            null
    }

    fun getPreferences(): TermuxAppSharedPreferences {
        return mPreferences!!
    }

    fun getProperties(): TermuxAppSharedProperties {
        return mProperties!!
    }


    private fun registerTermuxActivityBroadcastReceiver() {
        val intentFilter = IntentFilter()
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH)
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE)
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS)

        registerReceiver(mTermuxActivityBroadcastReceiver, intentFilter)
    }

    private fun unregisterTermuxActivityBroadcastReceiver() {
        unregisterReceiver(mTermuxActivityBroadcastReceiver)
    }

    private fun fixTermuxActivityBroadcastReceiverIntent(intent: Intent?) {
        if (intent == null) return

        val extraReloadStyle = intent.getStringExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE)
        if ("storage" == extraReloadStyle) {
            intent.removeExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE)
            intent.setAction(TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS)
        }
    }

    inner class TermuxActivityBroadcastReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent == null) return

            if (mIsVisible) {
                fixTermuxActivityBroadcastReceiverIntent(intent)

                when (intent.getAction()) {
                    TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH -> {
                        Logger.logDebug(LOG_TAG, "Received intent to notify app crash")
                        TermuxCrashUtils.notifyAppCrashFromCrashLogFile(context, LOG_TAG)
                        return
                    }
                    TERMUX_ACTIVITY.ACTION_RELOAD_STYLE -> {
                        Logger.logDebug(LOG_TAG, "Received intent to reload styling")
                        reloadActivityStyling(intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, true))
                        return
                    }
                    TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS -> {
                        Logger.logDebug(LOG_TAG, "Received intent to request storage permissions")
                        requestStoragePermission(false)
                        return
                    }
                    else -> {
                    }
                }
            }
        }
    }

    private fun reloadActivityStyling(recreateActivity: Boolean) {
        if (mProperties != null) {
            reloadProperties()

            if (mExtraKeysView != null) {
                mExtraKeysView!!.setButtonTextAllCaps(mProperties!!.shouldExtraKeysTextBeAllCaps())
                mExtraKeysView!!.reload(mTermuxTerminalExtraKeys!!.getExtraKeysInfo(), mTerminalToolbarDefaultHeight)
            }

            // Update NightMode.APP_NIGHT_MODE
            TermuxThemeUtils.setAppNightMode(mProperties!!.getNightMode())
        }

        setMargins()
        setTerminalToolbarHeight()

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this)

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient!!.onReloadActivityStyling()

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient!!.onReloadActivityStyling()

        // To change the activity and drawer theme, activity needs to be recreated.
        // It will destroy the activity, including all stored variables and views, and onCreate()
        // will be called again. Extra keys input text, terminal sessions and transcripts will be preserved.
        if (recreateActivity) {
            Logger.logDebug(LOG_TAG, "Recreating activity")
            this@TermuxActivity.recreate()
        }
    }


    companion object {

        private const val CONTEXT_MENU_SELECT_URL_ID = 0
        private const val CONTEXT_MENU_SHARE_TRANSCRIPT_ID = 1
        private const val CONTEXT_MENU_SHARE_SELECTED_TEXT = 10
        private const val CONTEXT_MENU_AUTOFILL_USERNAME = 11
        private const val CONTEXT_MENU_AUTOFILL_PASSWORD = 2
        private const val CONTEXT_MENU_RESET_TERMINAL_ID = 3
        private const val CONTEXT_MENU_KILL_PROCESS_ID = 4
        private const val CONTEXT_MENU_STYLING_ID = 5
        private const val CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON = 6
        private const val CONTEXT_MENU_HELP_ID = 7
        private const val CONTEXT_MENU_SETTINGS_ID = 8
        private const val CONTEXT_MENU_REPORT_ID = 9

        private const val ARG_TERMINAL_TOOLBAR_TEXT_INPUT = "terminal_toolbar_text_input"
        private const val ARG_ACTIVITY_RECREATED = "activity_recreated"

        private const val LOG_TAG = "TermuxActivity"

        fun updateTermuxActivityStyling(context: Context, recreateActivity: Boolean) {
            // Make sure that terminal styling is always applied.
            val stylingIntent = Intent(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE)
            stylingIntent.putExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, recreateActivity)
            context.sendBroadcast(stylingIntent)
        }

        fun startTermuxActivity(context: Context) {
            ActivityUtils.startActivity(context, newInstance(context))
        }

        fun newInstance(context: Context): Intent {
            val intent = Intent(context, TermuxActivity::class.java)
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return intent
        }
    }

}
