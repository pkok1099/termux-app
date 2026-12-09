package com.termux.app.terminal

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.termux.R
import com.termux.app.TermuxActivity
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession
import com.termux.shared.theme.NightMode
import com.termux.shared.theme.ThemeUtils

@SuppressLint("ViewConstructor")
class TermuxSessionsListViewController(activity: TermuxActivity, sessionList: kotlin.collections.MutableList<TermuxSession>) :
    ArrayAdapter<TermuxSession>(activity.getApplicationContext(), R.layout.item_terminal_sessions_list, sessionList),
    AdapterView.OnItemClickListener, AdapterView.OnItemLongClickListener {

    val mActivity: TermuxActivity = activity

    val boldSpan = StyleSpan(Typeface.BOLD)
    val italicSpan = StyleSpan(Typeface.ITALIC)

    @SuppressLint("SetTextI18n")
    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        var sessionRowView = convertView
        if (sessionRowView == null) {
            val inflater = mActivity.getLayoutInflater()
            sessionRowView = inflater.inflate(R.layout.item_terminal_sessions_list, parent, false)
        }

        val sessionTitleView = sessionRowView.findViewById<TextView>(R.id.session_title)

        val sessionAtRow = getItem(position)!!.getTerminalSession()
        if (sessionAtRow == null) {
            sessionTitleView.setText("null session")
            return sessionRowView
        }

        val shouldEnableDarkTheme = ThemeUtils.shouldEnableDarkTheme(mActivity, NightMode.getAppNightMode().getName())

        if (shouldEnableDarkTheme) {
            sessionTitleView.setBackground(
                ContextCompat.getDrawable(mActivity, R.drawable.session_background_black_selected)
            )
        }

        val name: String? = sessionAtRow.mSessionName
        val sessionTitle = sessionAtRow.getTitle() ?: ""

        val numberPart = "[" + (position + 1) + "] "
        val sessionNamePart = (if (TextUtils.isEmpty(name)) "" else name ?: "")
        val sessionTitlePart = (if (TextUtils.isEmpty(sessionTitle)) "" else ((if (sessionNamePart.isEmpty()) "" else "\n") + sessionTitle))

        val fullSessionTitle = numberPart + sessionNamePart + sessionTitlePart
        val fullSessionTitleStyled = SpannableString(fullSessionTitle)
        fullSessionTitleStyled.setSpan(boldSpan, 0, numberPart.length + sessionNamePart.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        fullSessionTitleStyled.setSpan(italicSpan, numberPart.length + sessionNamePart.length, fullSessionTitle.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

        sessionTitleView.setText(fullSessionTitleStyled)

        val sessionRunning = sessionAtRow.isRunning()

        if (sessionRunning) {
            sessionTitleView.setPaintFlags(sessionTitleView.getPaintFlags() and Paint.STRIKE_THRU_TEXT_FLAG.inv())
        } else {
            sessionTitleView.setPaintFlags(sessionTitleView.getPaintFlags() or Paint.STRIKE_THRU_TEXT_FLAG)
        }
        val defaultColor = if (shouldEnableDarkTheme) Color.WHITE else Color.BLACK
        val color = if (sessionRunning || sessionAtRow.getExitStatus() == 0) defaultColor else Color.RED
        sessionTitleView.setTextColor(color)
        return sessionRowView
    }

    override fun onItemClick(parent: AdapterView<*>, view: View, position: Int, id: Long) {
        val clickedSession = getItem(position)!!
        mActivity.getTermuxTerminalSessionClient()!!.setCurrentSession(clickedSession.getTerminalSession())
        mActivity.getDrawer().closeDrawers()
    }

    override fun onItemLongClick(parent: AdapterView<*>, view: View, position: Int, id: Long): Boolean {
        val selectedSession = getItem(position)!!
        mActivity.getTermuxTerminalSessionClient()!!.renameSession(selectedSession.getTerminalSession())
        return true
    }

}
