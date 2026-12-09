package com.termux.app.models

enum class UserAction(private val userActionName: String) {

    ABOUT("about"),
    REPORT_ISSUE_FROM_TRANSCRIPT("report issue from transcript");

    fun getName(): String {
        return userActionName
    }

}
