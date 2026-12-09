package com.termux.shared.file.filesystem

/**
 * Defines the bits for use with the [FileAttributes.permissions]
 * permissions attribute.
 *
 * The [FileAttributes] class defines methods for manipulating
 * set of permissions.
 *
 * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r3:libcore/ojluni/src/main/java/java/nio/file/attribute/PosixFilePermission.java
 */
enum class FilePermission {

    /** Read permission, owner. */
    OWNER_READ,

    /** Write permission, owner. */
    OWNER_WRITE,

    /** Execute/search permission, owner. */
    OWNER_EXECUTE,

    /** Read permission, group. */
    GROUP_READ,

    /** Write permission, group. */
    GROUP_WRITE,

    /** Execute/search permission, group. */
    GROUP_EXECUTE,

    /** Read permission, others. */
    OTHERS_READ,

    /** Write permission, others. */
    OTHERS_WRITE,

    /** Execute/search permission, others. */
    OTHERS_EXECUTE

}
