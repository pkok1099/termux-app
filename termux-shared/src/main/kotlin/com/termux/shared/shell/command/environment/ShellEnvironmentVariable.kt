package com.termux.shared.shell.command.environment

class ShellEnvironmentVariable : Comparable<ShellEnvironmentVariable> {

    /** The name for environment variable */
    var name: String

    /** The value for environment variable */
    var value: String?

    /** If environment variable [value] is already escaped. */
    var escaped: Boolean

    constructor(name: String, value: String?) : this(name, value, false)

    constructor(name: String, value: String?, escaped: Boolean) {
        this.name = name
        this.value = value
        this.escaped = escaped
    }

    override fun compareTo(other: ShellEnvironmentVariable): Int {
        return this.name.compareTo(other.name)
    }
}
