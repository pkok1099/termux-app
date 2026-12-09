package com.termux.shared.file

import android.os.Build
import android.system.Os

import com.google.common.io.RecursiveDeleteOption
import com.termux.shared.data.DataUtils
import com.termux.shared.errors.Error
import com.termux.shared.errors.Errno
import com.termux.shared.errors.FunctionErrno
import com.termux.shared.file.filesystem.FileType
import com.termux.shared.file.filesystem.FileTypes
import com.termux.shared.logger.Logger

import org.apache.commons.io.filefilter.AgeFileFilter
import org.apache.commons.io.filefilter.IOFileFilter

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.OutputStreamWriter
import java.io.Serializable
import java.nio.charset.Charset
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.util.Calendar
import java.util.Collections
import java.util.Locale
import java.util.regex.Pattern

object FileUtils {

    /** Required file permissions for the executable file for app usage. Executable file must have read and execute permissions */
    const val APP_EXECUTABLE_FILE_PERMISSIONS = "r-x" // Default: "r-x"
    /** Required file permissions for the working directory for app usage. Working directory must have read and write permissions.
     * Execute permissions should be attempted to be set, but ignored if they are missing */
    const val APP_WORKING_DIRECTORY_PERMISSIONS = "rwx" // Default: "rwx"

    private const val LOG_TAG = "FileUtils"

    /**
     * Get canonical path.
     *
     * If path is already an absolute path, then it is used as is to get canonical path.
     * If path is not an absolute path and `prefixForNonAbsolutePath` is not `null`, then
     * `prefixForNonAbsolutePath` + "/" is prefixed before path before getting canonical path.
     * If path is not an absolute path and `prefixForNonAbsolutePath` is `null`, then
     * "/" is prefixed before path before getting canonical path.
     *
     * If an exception is raised to get the canonical path, then absolute path is returned.
     *
     * @param path The `path` to convert.
     * @param prefixForNonAbsolutePath Optional prefix path to prefix before non-absolute paths. This
     *                                 can be set to `null` if non-absolute paths should
     *                                 be prefixed with "/". The call to [File.getCanonicalPath]
     *                                 will automatically do this anyways.
     * @return Returns the `canonical path`.
     */
    fun getCanonicalPath(path: String?, prefixForNonAbsolutePath: String?): String {
        val pathValue = path ?: ""

        val absolutePath: String

        // If path is already an absolute path
        if (pathValue.startsWith("/")) {
            absolutePath = pathValue
        } else {
            absolutePath = if (prefixForNonAbsolutePath != null)
                "$prefixForNonAbsolutePath/$pathValue"
            else
                "/$pathValue"
        }

        try {
            return File(absolutePath).canonicalPath
        } catch (e: Exception) {
        }

        return absolutePath
    }

    /**
     * Removes one or more forward slashes "//" with single slash "/"
     * Removes "./"
     * Removes trailing forward slash "/"
     *
     * @param path The `path` to convert.
     * @return Returns the `normalized path`.
     */
    fun normalizePath(pathParam: String?): String? {
        var path = pathParam ?: return null

        path = path.replace(Regex("/+"), "/")
        path = path.replace(Regex("\\./"), "")

        if (path.endsWith("/")) {
            path = path.replace(Regex("/+$"), "")
        }

        return path
    }

    /**
     * Convert special characters `\/:*?"<>|` to underscore.
     *
     * @param fileName The name to sanitize.
     * @param sanitizeWhitespaces If set to `true`, then white space characters ` \t\n` will be
     *                            converted.
     * @param toLower If set to `true`, then file name will be converted to lower case.
     * @return Returns the `sanitized name`.
     */
    fun sanitizeFileName(fileNameParam: String?, sanitizeWhitespaces: Boolean, toLower: Boolean): String? {
        var fileName = fileNameParam ?: return null

        if (sanitizeWhitespaces)
            fileName = fileName.replace(Regex("[\\\\/:*?\"<>| \t\n]"), "_")
        else
            fileName = fileName.replace(Regex("[\\\\/:*?\"<>|]"), "_")

        return if (toLower)
            fileName.lowercase(Locale.getDefault())
        else
            fileName
    }

    /**
     * Determines whether path is in `dirPath`. The `dirPath` is not canonicalized and
     * only normalized.
     *
     * @param path The `path` to check.
     * @param dirPath The `directory path` to check in.
     * @param ensureUnder If set to `true`, then it will be ensured that `path` is
     *                    under the directory and does not equal it.
     * @return Returns `true` if path in `dirPath`, otherwise returns `false`.
     */
    fun isPathInDirPath(path: String?, dirPath: String?, ensureUnder: Boolean): Boolean {
        return isPathInDirPaths(path, Collections.singletonList(dirPath), ensureUnder)
    }

    /**
     * Determines whether path is in one of the `dirPaths`. The `dirPaths` are not
     * canonicalized and only normalized.
     *
     * @param path The `path` to check.
     * @param dirPaths The `directory paths` to check in.
     * @param ensureUnder If set to `true`, then it will be ensured that `path` is
     *                    under the directories and does not equal it.
     * @return Returns `true` if path in `dirPaths`, otherwise returns `false`.
     */
    fun isPathInDirPaths(path: String?, dirPaths: List<String?>?, ensureUnder: Boolean): Boolean {
        if (path.isNullOrEmpty() || dirPaths == null || dirPaths.size < 1) return false

        val canonicalPath: String
        try {
            canonicalPath = File(path).canonicalPath
        } catch (e: Exception) {
            return false
        }

        for (dirPath in dirPaths) {
            val normalizedDirPath = normalizePath(dirPath)

            val isPathInDirPaths = if (ensureUnder)
                canonicalPath != normalizedDirPath && canonicalPath.startsWith("$normalizedDirPath/")
            else
                canonicalPath.startsWith("$normalizedDirPath/")

            if (isPathInDirPaths) return true
        }

        return false
    }

    /**
     * Validate that directory is empty or contains only files in `ignoredSubFilePaths`.
     *
     * If parent path of an ignored file exists, but ignored file itself does not exist, then directory
     * is not considered empty.
     *
     * @param label The optional label for directory to check. This can optionally be `null`.
     * @param filePath The `path` for directory to check.
     * @param ignoredSubFilePaths The list of absolute file paths under `filePath` dir.
     *                            Validation is done for the paths.
     * @param ignoreNonExistentFile The `boolean` that decides if it should be considered an
     *                              error if file to be checked doesn't exist.
     * @return Returns `null` if directory is empty or contains only files in `ignoredSubFilePaths`.
     * Returns `FileUtilsErrno#ERRNO_NON_EMPTY_DIRECTORY_FILE` if a file was found that did not
     * exist in the `ignoredSubFilePaths`, otherwise returns an appropriate `error` if
     * checking was not successful.
     */
    fun validateDirectoryFileEmptyOrOnlyContainsSpecificFiles(labelParam: String?, filePath: String?,
                                                              ignoredSubFilePaths: List<String>?,
                                                              ignoreNonExistentFile: Boolean): Error? {
        var label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "file path", "isDirectoryFileEmptyOrOnlyContainsSpecificFiles")

        try {
            val file = File(filePath)
            var fileType = getFileType(filePath, false)

            // If file exists but not a directory file
            if (fileType != FileType.NO_EXIST && fileType != FileType.DIRECTORY) {
                return FileUtilsErrno.ERRNO_NON_DIRECTORY_FILE_FOUND.getError(label + "directory", filePath).setLabel(label + "directory")
            }

            // If file does not exist
            if (fileType == FileType.NO_EXIST) {
                // If checking is to be ignored if file does not exist
                if (ignoreNonExistentFile)
                    return null
                else {
                    label += "directory to check if is empty or only contains specific files"
                    return FileUtilsErrno.ERRNO_FILE_NOT_FOUND_AT_PATH.getError(label, filePath).setLabel(label)
                }
            }

            val subFiles = file.listFiles()
            if (subFiles == null || subFiles.isEmpty())
                return null

            // If sub files exists but no file should be ignored
            if (ignoredSubFilePaths == null || ignoredSubFilePaths.size == 0)
                return FileUtilsErrno.ERRNO_NON_EMPTY_DIRECTORY_FILE.getError(label, filePath)

            // If a sub file does not exist in ignored file path
            if (nonIgnoredSubFileExists(subFiles, ignoredSubFilePaths)) {
                return FileUtilsErrno.ERRNO_NON_EMPTY_DIRECTORY_FILE.getError(label, filePath)
            }

        } catch (e: Exception) {
            return FileUtilsErrno.ERRNO_VALIDATE_DIRECTORY_EMPTY_OR_ONLY_CONTAINS_SPECIFIC_FILES_FAILED_WITH_EXCEPTION.getError(e, label + "directory", filePath, e.message)
        }

        return null
    }

    /**
     * Check if `subFiles` contains contains a file not in `ignoredSubFilePaths`.
     *
     * If parent path of an ignored file exists, but ignored file itself does not exist, then directory
     * is not considered empty.
     *
     * This function should ideally not be called by itself but through
     * [validateDirectoryFileEmptyOrOnlyContainsSpecificFiles].
     *
     * @param subFiles The list of files of a directory to check.
     * @param ignoredSubFilePaths The list of absolute file paths under `filePath` dir.
     *                            Validation is done for the paths.
     * @return Returns `true` if a file was found that did not exist in the `ignoredSubFilePaths`,
     * otherwise  `false`.
     */
    fun nonIgnoredSubFileExists(subFiles: Array<File>?, ignoredSubFilePaths: List<String>): Boolean {
        if (subFiles == null || subFiles.isEmpty()) return false

        for (subFile in subFiles) {
            val subFilePath = subFile.absolutePath
            // If sub file does not exist in ignored sub file paths
            if (!ignoredSubFilePaths.contains(subFilePath)) {
                var isParentPath = false
                for (ignoredSubFilePath in ignoredSubFilePaths) {
                    if (ignoredSubFilePath.startsWith("$subFilePath/") && fileExists(ignoredSubFilePath, false)) {
                        isParentPath = true
                        break
                    }
                }
                // If sub file is not a parent of any existing ignored sub file paths
                if (!isParentPath) {
                    return true
                }
            }

            if (getFileType(subFilePath, false) == FileType.DIRECTORY) {
                // If non ignored sub file found, then early exit, otherwise continue looking
                if (nonIgnoredSubFileExists(subFile.listFiles(), ignoredSubFilePaths))
                    return true
            }
        }

        return false
    }

    /**
     * Checks whether a regular file exists at `filePath`.
     *
     * @param filePath The `path` for regular file to check.
     * @param followLinks The `boolean` that decides if symlinks will be followed while
     *                       finding if file exists. Check [getFileType]
     *                       for details.
     * @return Returns `true` if regular file exists, otherwise `false`.
     */
    fun regularFileExists(filePath: String?, followLinks: Boolean): Boolean {
        return getFileType(filePath, followLinks) == FileType.REGULAR
    }

    /**
     * Checks whether a directory file exists at `filePath`.
     *
     * @param filePath The `path` for directory file to check.
     * @param followLinks The `boolean` that decides if symlinks will be followed while
     *                       finding if file exists. Check [getFileType]
     *                       for details.
     * @return Returns `true` if directory file exists, otherwise `false`.
     */
    fun directoryFileExists(filePath: String?, followLinks: Boolean): Boolean {
        return getFileType(filePath, followLinks) == FileType.DIRECTORY
    }

    /**
     * Checks whether a symlink file exists at `filePath`.
     *
     * @param filePath The `path` for symlink file to check.
     * @return Returns `true` if symlink file exists, otherwise `false`.
     */
    fun symlinkFileExists(filePath: String?): Boolean {
        return getFileType(filePath, false) == FileType.SYMLINK
    }

    /**
     * Checks whether a regular or directory file exists at `filePath`.
     *
     * @param filePath The `path` for regular file to check.
     * @param followLinks The `boolean` that decides if symlinks will be followed while
     *                       finding if file exists. Check [getFileType]
     *                       for details.
     * @return Returns `true` if regular or directory file exists, otherwise `false`.
     */
    fun regularOrDirectoryFileExists(filePath: String?, followLinks: Boolean): Boolean {
        val fileType = getFileType(filePath, followLinks)
        return fileType == FileType.REGULAR || fileType == FileType.DIRECTORY
    }

    /**
     * Checks whether any file exists at `filePath`.
     *
     * @param filePath The `path` for file to check.
     * @param followLinks The `boolean` that decides if symlinks will be followed while
     *                       finding if file exists. Check [getFileType]
     *                       for details.
     * @return Returns `true` if file exists, otherwise `false`.
     */
    fun fileExists(filePath: String?, followLinks: Boolean): Boolean {
        return getFileType(filePath, followLinks) != FileType.NO_EXIST
    }

    /**
     * Get the type of file that exists at `filePath`.
     *
     * This function is a wrapper for
     * [FileTypes.getFileType]
     *
     * @param filePath The `path` for file to check.
     * @param followLinks The `boolean` that decides if symlinks will be followed while
     *                       finding type. If set to `true`, then type of symlink target will
     *                       be returned if file at `filePath` is a symlink. If set to
     *                       `false`, then type of file at `filePath` itself will be
     *                       returned.
     * @return Returns the [FileType] of file.
     */
    fun getFileType(filePath: String?, followLinks: Boolean): FileType {
        return FileTypes.getFileType(filePath, followLinks)
    }

    /**
     * Validate the existence and permissions of regular file at path.
     *
     * If the `parentDirPath` is not `null`, then setting of missing permissions will
     * only be done if `path` is under `parentDirPath`.
     *
     * @param label The optional label for the regular file. This can optionally be `null`.
     * @param filePath The `path` for file to validate. Symlinks will not be followed.
     * @param parentDirPath The optional `parent directory path` to restrict operations to.
     *                      This can optionally be `null`. It is not canonicalized and only normalized.
     * @param permissionsToCheck The 3 character string that contains the "r", "w", "x" or "-" in-order.
     * @param setPermissions The `boolean` that decides if permissions are to be
     *                              automatically set defined by `permissionsToCheck`.
     * @param setMissingPermissionsOnly The `boolean` that decides if only missing permissions
     *                                  are to be set or if they should be overridden.
     * @param ignoreErrorsIfPathIsUnderParentDirPath The `boolean` that decides if permission
     *                                               errors are to be ignored if path is under
     *                                               `parentDirPath`.
     * @return Returns the `error` if path is not a regular file, or validating permissions
     * failed, otherwise `null`.
     */
    fun validateRegularFileExistenceAndPermissions(labelParam: String?, filePath: String?, parentDirPath: String?,
                                                   permissionsToCheck: String?, setPermissions: Boolean, setMissingPermissionsOnly: Boolean,
                                                   ignoreErrorsIfPathIsUnderParentDirPath: Boolean): Error? {
        var label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "regular file path", "validateRegularFileExistenceAndPermissions")

        try {
            var fileType = getFileType(filePath, false)

            // If file exists but not a regular file
            if (fileType != FileType.NO_EXIST && fileType != FileType.REGULAR) {
                return FileUtilsErrno.ERRNO_NON_REGULAR_FILE_FOUND.getError(label + "file", filePath).setLabel(label + "file")
            }

            var isPathUnderParentDirPath = false
            if (parentDirPath != null) {
                // The path can only be under parent directory path
                isPathUnderParentDirPath = isPathInDirPath(filePath, parentDirPath, true)
            }

            // If setPermissions is enabled and path is a regular file
            if (setPermissions && permissionsToCheck != null && fileType == FileType.REGULAR) {
                // If there is not parentDirPath restriction or path is under parentDirPath
                if (parentDirPath == null || (isPathUnderParentDirPath && getFileType(parentDirPath, false) == FileType.DIRECTORY)) {
                    if (setMissingPermissionsOnly)
                        setMissingFilePermissions(label + "file", filePath, permissionsToCheck)
                    else
                        setFilePermissions(label + "file", filePath, permissionsToCheck)
                }
            }

            // If path is not a regular file
            // Regular files cannot be automatically created so we do not ignore if missing
            if (fileType != FileType.REGULAR) {
                label += "regular file"
                return FileUtilsErrno.ERRNO_FILE_NOT_FOUND_AT_PATH.getError(label, filePath).setLabel(label)
            }

            // If there is not parentDirPath restriction or path is not under parentDirPath or
            // if permission errors must not be ignored for paths under parentDirPath
            if (parentDirPath == null || !isPathUnderParentDirPath || !ignoreErrorsIfPathIsUnderParentDirPath) {
                if (permissionsToCheck != null) {
                    // Check if permissions are missing
                    return checkMissingFilePermissions(label + "regular", filePath, permissionsToCheck, false)
                }
            }
        } catch (e: Exception) {
            return FileUtilsErrno.ERRNO_VALIDATE_FILE_EXISTENCE_AND_PERMISSIONS_FAILED_WITH_EXCEPTION.getError(e, label + "file", filePath, e.message)
        }

        return null
    }

    /**
     * Validate the existence and permissions of directory file at path.
     *
     * If the `parentDirPath` is not `null`, then creation of missing directory and
     * setting of missing permissions will only be done if `path` is under
     * `parentDirPath` or equals `parentDirPath`.
     *
     * @param label The optional label for the directory file. This can optionally be `null`.
     * @param filePath The `path` for file to validate or create. Symlinks will not be followed.
     * @param parentDirPath The optional `parent directory path` to restrict operations to.
     *                      This can optionally be `null`. It is not canonicalized and only normalized.
     * @param createDirectoryIfMissing The `boolean` that decides if directory file
     *                                 should be created if its missing.
     * @param permissionsToCheck The 3 character string that contains the "r", "w", "x" or "-" in-order.
     * @param setPermissions The `boolean` that decides if permissions are to be
     *                              automatically set defined by `permissionsToCheck`.
     * @param setMissingPermissionsOnly The `boolean` that decides if only missing permissions
     *                                  are to be set or if they should be overridden.
     * @param ignoreErrorsIfPathIsInParentDirPath The `boolean` that decides if existence
     *                                  and permission errors are to be ignored if path is
     *                                  in `parentDirPath`.
     * @param ignoreIfNotExecutable The `boolean` that decides if missing executable permission
     *                              error is to be ignored. This allows making an attempt to set
     *                              executable permissions, but ignoring if it fails.
     * @return Returns the `error` if path is not a directory file, failed to create it,
     * or validating permissions failed, otherwise `null`.
     */
    fun validateDirectoryFileExistenceAndPermissions(labelParam: String?, filePath: String?, parentDirPath: String?, createDirectoryIfMissing: Boolean,
                                                     permissionsToCheck: String?, setPermissions: Boolean, setMissingPermissionsOnly: Boolean,
                                                     ignoreErrorsIfPathIsInParentDirPath: Boolean, ignoreIfNotExecutable: Boolean): Error? {
        var label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "directory file path", "validateDirectoryExistenceAndPermissions")

        try {
            val file = File(filePath)
            var fileType = getFileType(filePath, false)

            // If file exists but not a directory file
            if (fileType != FileType.NO_EXIST && fileType != FileType.DIRECTORY) {
                return FileUtilsErrno.ERRNO_NON_DIRECTORY_FILE_FOUND.getError(label + "directory", filePath).setLabel(label + "directory")
            }

            var isPathInParentDirPath = false
            if (parentDirPath != null) {
                // The path can be equal to parent directory path or under it
                isPathInParentDirPath = isPathInDirPath(filePath, parentDirPath, false)
            }

            if (createDirectoryIfMissing || setPermissions) {
                // If there is not parentDirPath restriction or path is in parentDirPath
                if (parentDirPath == null || (isPathInParentDirPath && getFileType(parentDirPath, false) == FileType.DIRECTORY)) {
                    // If createDirectoryIfMissing is enabled and no file exists at path, then create directory
                    if (createDirectoryIfMissing && fileType == FileType.NO_EXIST) {
                        Logger.logVerbose(LOG_TAG, "Creating $label directory file at path \"$filePath\"")
                        // Create directory and update fileType if successful, otherwise return with error
                        // It "might" be possible that mkdirs returns false even though directory was created
                        val result = file.mkdirs()
                        fileType = getFileType(filePath, false)
                        if (!result && fileType != FileType.DIRECTORY)
                            return FileUtilsErrno.ERRNO_CREATING_FILE_FAILED.getError(label + "directory file", filePath)
                    }

                    // If setPermissions is enabled and path is a directory
                    if (setPermissions && permissionsToCheck != null && fileType == FileType.DIRECTORY) {
                        if (setMissingPermissionsOnly)
                            setMissingFilePermissions(label + "directory", filePath, permissionsToCheck)
                        else
                            setFilePermissions(label + "directory", filePath, permissionsToCheck)
                    }
                }
            }

            // If there is not parentDirPath restriction or path is not in parentDirPath or
            // if existence or permission errors must not be ignored for paths in parentDirPath
            if (parentDirPath == null || !isPathInParentDirPath || !ignoreErrorsIfPathIsInParentDirPath) {
                // If path is not a directory
                // Directories can be automatically created so we can ignore if missing with above check
                if (fileType != FileType.DIRECTORY) {
                    label += "directory"
                    return FileUtilsErrno.ERRNO_FILE_NOT_FOUND_AT_PATH.getError(label, filePath).setLabel(label)
                }

                if (permissionsToCheck != null) {
                    // Check if permissions are missing
                    return checkMissingFilePermissions(label + "directory", filePath, permissionsToCheck, ignoreIfNotExecutable)
                }
            }
        } catch (e: Exception) {
            return FileUtilsErrno.ERRNO_VALIDATE_DIRECTORY_EXISTENCE_AND_PERMISSIONS_FAILED_WITH_EXCEPTION.getError(e, label + "directory file", filePath, e.message)
        }

        return null
    }

    /**
     * Create a regular file at path.
     *
     * This function is a wrapper for
     * [validateDirectoryFileExistenceAndPermissions].
     *
     * @param filePath The `path` for regular file to create.
     * @return Returns the `error` if path is not a regular file or failed to create it,
     * otherwise `null`.
     */
    fun createRegularFile(filePath: String?): Error? {
        return createRegularFile(null, filePath)
    }

    /**
     * Create a regular file at path.
     *
     * This function is a wrapper for
     * [validateDirectoryFileExistenceAndPermissions].
     *
     * @param label The optional label for the regular file. This can optionally be `null`.
     * @param filePath The `path` for regular file to create.
     * @return Returns the `error` if path is not a regular file or failed to create it,
     * otherwise `null`.
     */
    fun createRegularFile(label: String?, filePath: String?): Error? {
        return createRegularFile(label, filePath,
            null, false, false)
    }

    /**
     * Create a regular file at path.
     *
     * This function is a wrapper for
     * [validateRegularFileExistenceAndPermissions].
     *
     * @param label The optional label for the regular file. This can optionally be `null`.
     * @param filePath The `path` for regular file to create.
     * @param permissionsToCheck The 3 character string that contains the "r", "w", "x" or "-" in-order.
     * @param setPermissions The `boolean` that decides if permissions are to be
     *                              automatically set defined by `permissionsToCheck`.
     * @param setMissingPermissionsOnly The `boolean` that decides if only missing permissions
     *                                  are to be set or if they should be overridden.
     * @return Returns the `error` if path is not a regular file, failed to create it,
     * or validating permissions failed, otherwise `null`.
     */
    fun createRegularFile(labelParam: String?, filePath: String?,
                          permissionsToCheck: String?, setPermissions: Boolean, setMissingPermissionsOnly: Boolean): Error? {
        val label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "file path", "createRegularFile")

        val error: Error?

        val file = File(filePath)
        var fileType = getFileType(filePath, false)

        // If file exists but not a regular file
        if (fileType != FileType.NO_EXIST && fileType != FileType.REGULAR) {
            return FileUtilsErrno.ERRNO_NON_REGULAR_FILE_FOUND.getError(label + "file", filePath).setLabel(label + "file")
        }

        // If regular file already exists
        if (fileType == FileType.REGULAR) {
            return null
        }

        // Create the file parent directory
        error = createParentDirectoryFile(label + "regular file parent", filePath)
        if (error != null)
            return error

        try {
            Logger.logVerbose(LOG_TAG, "Creating $label regular file at path \"$filePath\"")

            if (!file.createNewFile())
                return FileUtilsErrno.ERRNO_CREATING_FILE_FAILED.getError(label + "regular file", filePath)
        } catch (e: Exception) {
            return FileUtilsErrno.ERRNO_CREATING_FILE_FAILED_WITH_EXCEPTION.getError(e, label + "regular file", filePath, e.message)
        }

        return validateRegularFileExistenceAndPermissions(label, filePath,
            null,
            permissionsToCheck, setPermissions, setMissingPermissionsOnly,
            false)
    }

    /**
     * Create parent directory of file at path.
     *
     * This function is a wrapper for
     * [validateDirectoryFileExistenceAndPermissions].
     *
     * @param label The optional label for the parent directory file. This can optionally be `null`.
     * @param filePath The `path` for file whose parent needs to be created.
     * @return Returns the `error` if parent path is not a directory file or failed to create it,
     * otherwise `null`.
     */
    fun createParentDirectoryFile(label: String?, filePath: String?): Error? {
        if (filePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "file path", "createParentDirectoryFile")

        val file = File(filePath)
        val fileParentPath = file.parent

        return if (fileParentPath != null)
            createDirectoryFile(label, fileParentPath,
                null, false, false)
        else
            null
    }

    /**
     * Create a directory file at path.
     *
     * This function is a wrapper for
     * [validateDirectoryFileExistenceAndPermissions].
     *
     * @param filePath The `path` for directory file to create.
     * @return Returns the `error` if path is not a directory file or failed to create it,
     * otherwise `null`.
     */
    fun createDirectoryFile(filePath: String?): Error? {
        return createDirectoryFile(null, filePath)
    }

    /**
     * Create a directory file at path.
     *
     * This function is a wrapper for
     * [validateDirectoryFileExistenceAndPermissions].
     *
     * @param label The optional label for the directory file. This can optionally be `null`.
     * @param filePath The `path` for directory file to create.
     * @return Returns the `error` if path is not a directory file or failed to create it,
     * otherwise `null`.
     */
    fun createDirectoryFile(label: String?, filePath: String?): Error? {
        return createDirectoryFile(label, filePath,
            null, false, false)
    }

    /**
     * Create a directory file at path.
     *
     * This function is a wrapper for
     * [validateDirectoryFileExistenceAndPermissions].
     *
     * @param label The optional label for the directory file. This can optionally be `null`.
     * @param filePath The `path` for directory file to create.
     * @param permissionsToCheck The 3 character string that contains the "r", "w", "x" or "-" in-order.
     * @param setPermissions The `boolean` that decides if permissions are to be
     *                              automatically set defined by `permissionsToCheck`.
     * @param setMissingPermissionsOnly The `boolean` that decides if only missing permissions
     *                                  are to be set or if they should be overridden.
     * @return Returns the `error` if path is not a directory file, failed to create it,
     * or validating permissions failed, otherwise `null`.
     */
    fun createDirectoryFile(label: String?, filePath: String?,
                            permissionsToCheck: String?, setPermissions: Boolean, setMissingPermissionsOnly: Boolean): Error? {
        return validateDirectoryFileExistenceAndPermissions(label, filePath,
            null, true,
            permissionsToCheck, setPermissions, setMissingPermissionsOnly,
            false, false)
    }

    /**
     * Create a symlink file at path.
     *
     * This function is a wrapper for
     * [createSymlinkFile].
     *
     * Dangling symlinks will be allowed.
     * Symlink destination will be overwritten if it already exists but only if its a symlink.
     *
     * @param targetFilePath The `path` TO which the symlink file will be created.
     * @param destFilePath The `path` AT which the symlink file will be created.
     * @return Returns the `error` if path is not a symlink file, failed to create it,
     * otherwise `null`.
     */
    fun createSymlinkFile(targetFilePath: String?, destFilePath: String?): Error? {
        return createSymlinkFile(null, targetFilePath, destFilePath,
            true, true, true)
    }

    /**
     * Create a symlink file at path.
     *
     * This function is a wrapper for
     * [createSymlinkFile].
     *
     * Dangling symlinks will be allowed.
     * Symlink destination will be overwritten if it already exists but only if its a symlink.
     *
     * @param label The optional label for the symlink file. This can optionally be `null`.
     * @param targetFilePath The `path` TO which the symlink file will be created.
     * @param destFilePath The `path` AT which the symlink file will be created.
     * @return Returns the `error` if path is not a symlink file, failed to create it,
     * otherwise `null`.
     */
    fun createSymlinkFile(label: String?, targetFilePath: String?, destFilePath: String?): Error? {
        return createSymlinkFile(label, targetFilePath, destFilePath,
            true, true, true)
    }

    /**
     * Create a symlink file at path.
     *
     * @param label The optional label for the symlink file. This can optionally be `null`.
     * @param targetFilePath The `path` TO which the symlink file will be created.
     * @param destFilePath The `path` AT which the symlink file will be created.
     * @param allowDangling The `boolean` that decides if it should be considered an
     *                              error if source file doesn't exist.
     * @param overwrite The `boolean` that decides if destination file should be overwritten if
     *                  it already exists. If set to `true`, then destination file will be
     *                  deleted before symlink is created.
     * @param overwriteOnlyIfDestIsASymlink The `boolean` that decides if overwrite should
     *                                         only be done if destination file is also a symlink.
     * @return Returns the `error` if path is not a symlink file, failed to create it,
     * or validating permissions failed, otherwise `null`.
     */
    fun createSymlinkFile(labelParam: String?, targetFilePath: String?, destFilePath: String?,
                          allowDangling: Boolean, overwrite: Boolean, overwriteOnlyIfDestIsASymlink: Boolean): Error? {
        var label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (targetFilePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "target file path", "createSymlinkFile")
        if (destFilePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "destination file path", "createSymlinkFile")

        val error: Error?

        try {
            val destFile = File(destFilePath)

            var targetFileAbsolutePath = targetFilePath
            // If target path is relative instead of absolute
            if (!targetFilePath.startsWith("/")) {
                val destFileParentPath = destFile.parent
                if (destFileParentPath != null)
                    targetFileAbsolutePath = "$destFileParentPath/$targetFilePath"
            }

            val targetFileType = getFileType(targetFileAbsolutePath, false)
            val destFileType = getFileType(destFilePath, false)

            // If target file does not exist
            if (targetFileType == FileType.NO_EXIST) {
                // If dangling symlink should not be allowed, then return with error
                if (!allowDangling) {
                    label += "symlink target file"
                    return FileUtilsErrno.ERRNO_FILE_NOT_FOUND_AT_PATH.getError(label, targetFileAbsolutePath).setLabel(label)
                }
            }

            // If destination exists
            if (destFileType != FileType.NO_EXIST) {
                // If destination must not be overwritten
                if (!overwrite) {
                    return null
                }

                // If overwriteOnlyIfDestIsASymlink is enabled but destination file is not a symlink
                if (overwriteOnlyIfDestIsASymlink && destFileType != FileType.SYMLINK)
                    return FileUtilsErrno.ERRNO_CANNOT_OVERWRITE_A_NON_SYMLINK_FILE_TYPE.getError(label + " file", destFilePath, targetFilePath, destFileType.getName())

                // Delete the destination file
                error = deleteFile(label + "symlink destination", destFilePath, true)
                if (error != null)
                    return error
            } else {
                // Create the destination file parent directory
                error = createParentDirectoryFile(label + "symlink destination file parent", destFilePath)
                if (error != null)
                    return error
            }

            // create a symlink at destFilePath to targetFilePath
            Logger.logVerbose(LOG_TAG, "Creating $label symlink file at path \"$destFilePath\" to \"$targetFilePath\"")
            Os.symlink(targetFilePath, destFilePath)
        } catch (e: Exception) {
            return FileUtilsErrno.ERRNO_CREATING_SYMLINK_FILE_FAILED_WITH_EXCEPTION.getError(e, label + "symlink file", destFilePath, targetFilePath, e.message)
        }

        return null
    }

    /**
     * Copy a regular file from `sourceFilePath` to `destFilePath`.
     *
     * This function is a wrapper for
     * [copyOrMoveFile].
     *
     * If destination file already exists, then it will be overwritten, but only if its a regular
     * file, otherwise an error will be returned.
     *
     * @param label The optional label for file to copy. This can optionally be `null`.
     * @param srcFilePath The `source path` for file to copy.
     * @param destFilePath The `destination path` for file to copy.
     * @param ignoreNonExistentSrcFile The `boolean` that decides if it should be considered an
     *                              error if source file to copied doesn't exist.
     * @return Returns the `error` if copy was not successful, otherwise `null`.
     */
    fun copyRegularFile(label: String?, srcFilePath: String?, destFilePath: String?, ignoreNonExistentSrcFile: Boolean): Error? {
        return copyOrMoveFile(label, srcFilePath, destFilePath,
            false, ignoreNonExistentSrcFile, FileType.REGULAR.getValue(),
            true, true)
    }

    /**
     * Move a regular file from `sourceFilePath` to `destFilePath`.
     *
     * This function is a wrapper for
     * [copyOrMoveFile].
     *
     * If destination file already exists, then it will be overwritten, but only if its a regular
     * file, otherwise an error will be returned.
     *
     * @param label The optional label for file to move. This can optionally be `null`.
     * @param srcFilePath The `source path` for file to move.
     * @param destFilePath The `destination path` for file to move.
     * @param ignoreNonExistentSrcFile The `boolean` that decides if it should be considered an
     *                              error if source file to moved doesn't exist.
     * @return Returns the `error` if move was not successful, otherwise `null`.
     */
    fun moveRegularFile(label: String?, srcFilePath: String?, destFilePath: String?, ignoreNonExistentSrcFile: Boolean): Error? {
        return copyOrMoveFile(label, srcFilePath, destFilePath,
            true, ignoreNonExistentSrcFile, FileType.REGULAR.getValue(),
            true, true)
    }

    /**
     * Copy a directory file from `sourceFilePath` to `destFilePath`.
     *
     * This function is a wrapper for
     * [copyOrMoveFile].
     *
     * If destination file already exists, then it will be overwritten, but only if its a directory
     * file, otherwise an error will be returned.
     *
     * @param label The optional label for file to copy. This can optionally be `null`.
     * @param srcFilePath The `source path` for file to copy.
     * @param destFilePath The `destination path` for file to copy.
     * @param ignoreNonExistentSrcFile The `boolean` that decides if it should be considered an
     *                              error if source file to copied doesn't exist.
     * @return Returns the `error` if copy was not successful, otherwise `null`.
     */
    fun copyDirectoryFile(label: String?, srcFilePath: String?, destFilePath: String?, ignoreNonExistentSrcFile: Boolean): Error? {
        return copyOrMoveFile(label, srcFilePath, destFilePath,
            false, ignoreNonExistentSrcFile, FileType.DIRECTORY.getValue(),
            true, true)
    }

    /**
     * Move a directory file from `sourceFilePath` to `destFilePath`.
     *
     * This function is a wrapper for
     * [copyOrMoveFile].
     *
     * If destination file already exists, then it will be overwritten, but only if its a directory
     * file, otherwise an error will be returned.
     *
     * @param label The optional label for file to move. This can optionally be `null`.
     * @param srcFilePath The `source path` for file to move.
     * @param destFilePath The `destination path` for file to move.
     * @param ignoreNonExistentSrcFile The `boolean` that decides if it should be considered an
     *                              error if source file to moved doesn't exist.
     * @return Returns the `error` if move was not successful, otherwise `null`.
     */
    fun moveDirectoryFile(label: String?, srcFilePath: String?, destFilePath: String?, ignoreNonExistentSrcFile: Boolean): Error? {
        return copyOrMoveFile(label, srcFilePath, destFilePath,
            true, ignoreNonExistentSrcFile, FileType.DIRECTORY.getValue(),
            true, true)
    }

    /**
     * Copy a symlink file from `sourceFilePath` to `destFilePath`.
     *
     * This function is a wrapper for
     * [copyOrMoveFile].
     *
     * If destination file already exists, then it will be overwritten, but only if its a symlink
     * file, otherwise an error will be returned.
     *
     * @param label The optional label for file to copy. This can optionally be `null`.
     * @param srcFilePath The `source path` for file to copy.
     * @param destFilePath The `destination path` for file to copy.
     * @param ignoreNonExistentSrcFile The `boolean` that decides if it should be considered an
     *                              error if source file to copied doesn't exist.
     * @return Returns the `error` if copy was not successful, otherwise `null`.
     */
    fun copySymlinkFile(label: String?, srcFilePath: String?, destFilePath: String?, ignoreNonExistentSrcFile: Boolean): Error? {
        return copyOrMoveFile(label, srcFilePath, destFilePath,
            false, ignoreNonExistentSrcFile, FileType.SYMLINK.getValue(),
            true, true)
    }

    /**
     * Move a symlink file from `sourceFilePath` to `destFilePath`.
     *
     * This function is a wrapper for
     * [copyOrMoveFile].
     *
     * If destination file already exists, then it will be overwritten, but only if its a symlink
     * file, otherwise an error will be returned.
     *
     * @param label The optional label for file to move. This can optionally be `null`.
     * @param srcFilePath The `source path` for file to move.
     * @param destFilePath The `destination path` for file to move.
     * @param ignoreNonExistentSrcFile The `boolean` that decides if it should be considered an
     *                              error if source file to moved doesn't exist.
     * @return Returns the `error` if move was not successful, otherwise `null`.
     */
    fun moveSymlinkFile(label: String?, srcFilePath: String?, destFilePath: String?, ignoreNonExistentSrcFile: Boolean): Error? {
        return copyOrMoveFile(label, srcFilePath, destFilePath,
            true, ignoreNonExistentSrcFile, FileType.SYMLINK.getValue(),
            true, true)
    }

    /**
     * Copy a file from `sourceFilePath` to `destFilePath`.
     *
     * This function is a wrapper for
     * [copyOrMoveFile].
     *
     * If destination file already exists, then it will be overwritten, but only if its the same file
     * type as the source, otherwise an error will be returned.
     *
     * @param label The optional label for file to copy. This can optionally be `null`.
     * @param srcFilePath The `source path` for file to copy.
     * @param destFilePath The `destination path` for file to copy.
     * @param ignoreNonExistentSrcFile The `boolean` that decides if it should be considered an
     *                              error if source file to copied doesn't exist.
     * @return Returns the `error` if copy was not successful, otherwise `null`.
     */
    fun copyFile(label: String?, srcFilePath: String?, destFilePath: String?, ignoreNonExistentSrcFile: Boolean): Error? {
        return copyOrMoveFile(label, srcFilePath, destFilePath,
            false, ignoreNonExistentSrcFile, FileTypes.FILE_TYPE_NORMAL_FLAGS,
            true, true)
    }

    /**
     * Move a file from `sourceFilePath` to `destFilePath`.
     *
     * This function is a wrapper for
     * [copyOrMoveFile].
     *
     * If destination file already exists, then it will be overwritten, but only if its the same file
     * type as the source, otherwise an error will be returned.
     *
     * @param label The optional label for file to move. This can optionally be `null`.
     * @param srcFilePath The `source path` for file to move.
     * @param destFilePath The `destination path` for file to move.
     * @param ignoreNonExistentSrcFile The `boolean` that decides if it should be considered an
     *                              error if source file to moved doesn't exist.
     * @return Returns the `error` if move was not successful, otherwise `null`.
     */
    fun moveFile(label: String?, srcFilePath: String?, destFilePath: String?, ignoreNonExistentSrcFile: Boolean): Error? {
        return copyOrMoveFile(label, srcFilePath, destFilePath,
            true, ignoreNonExistentSrcFile, FileTypes.FILE_TYPE_NORMAL_FLAGS,
            true, true)
    }

    /**
     * Copy or move a file from `sourceFilePath` to `destFilePath`.
     *
     * The `sourceFilePath` and `destFilePath` must be the canonical path to the source
     * and destination since symlinks will not be followed.
     *
     * If the `sourceFilePath` or `destFilePath` is a canonical path to a directory,
     * then any symlink files found under the directory will be deleted, but not their targets when
     * deleting source after move and deleting destination before copy/move.
     *
     * @param label The optional label for file to copy or move. This can optionally be `null`.
     * @param srcFilePath The `source path` for file to copy or move.
     * @param destFilePath The `destination path` for file to copy or move.
     * @param moveFile The `boolean` that decides if source file needs to be copied or moved.
     *                 If set to `true`, then source file will be moved, otherwise it will be
     *                 copied.
     * @param ignoreNonExistentSrcFile The `boolean` that decides if it should be considered an
     *                              error if source file to copied or moved doesn't exist.
     * @param allowedFileTypeFlags The flags that are matched against the source file's [FileType]
     *                             to see if it should be copied/moved or not. This is a safety measure
     *                             to prevent accidental copy/move/delete of the wrong type of file,
     *                             like a directory instead of a regular file. You can pass
     *                             [FileTypes.FILE_TYPE_ANY_FLAGS] to allow copy/move of any file type.
     * @param overwrite The `boolean` that decides if destination file should be overwritten if
     *                  it already exists. If set to `true`, then destination file will be
     *                  deleted before source is copied or moved.
     * @param overwriteOnlyIfDestSameFileTypeAsSrc The `boolean` that decides if overwrite should
     *                                         only be done if destination file is also the same file
     *                                          type as the source file.
     * @return Returns the `error` if copy or move was not successful, otherwise `null`.
     */
    fun copyOrMoveFile(labelParam: String?, srcFilePath: String?, destFilePath: String?,
                       moveFile: Boolean, ignoreNonExistentSrcFile: Boolean, allowedFileTypeFlags: Int,
                       overwrite: Boolean, overwriteOnlyIfDestSameFileTypeAsSrc: Boolean): Error? {
        var label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (srcFilePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "source file path", "copyOrMoveFile")
        if (destFilePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "destination file path", "copyOrMoveFile")

        val mode = if (moveFile) "Moving" else "Copying"
        val modePast = if (moveFile) "moved" else "copied"

        var error: Error?

        try {
            Logger.logVerbose(LOG_TAG, mode + " " + label + "source file from \"" + srcFilePath + "\" to destination \"" + destFilePath + "\"")

            val srcFile = File(srcFilePath)
            val destFile = File(destFilePath)

            val srcFileType = getFileType(srcFilePath, false)
            val destFileType = getFileType(destFilePath, false)

            val srcFileCanonicalPath = srcFile.canonicalPath
            val destFileCanonicalPath = destFile.canonicalPath

            // If source file does not exist
            if (srcFileType == FileType.NO_EXIST) {
                // If copy or move is to be ignored if source file is not found
                if (ignoreNonExistentSrcFile)
                    return null
                else {
                    // Else return with error
                    label += "source file"
                    return FileUtilsErrno.ERRNO_FILE_NOT_FOUND_AT_PATH.getError(label, srcFilePath).setLabel(label)
                }
            }

            // If the file type of the source file does not exist in the allowedFileTypeFlags, then return with error
            if ((allowedFileTypeFlags and srcFileType.getValue()) <= 0)
                return FileUtilsErrno.ERRNO_FILE_NOT_AN_ALLOWED_FILE_TYPE.getError(label + "source file meant to be " + modePast, srcFilePath, FileTypes.convertFileTypeFlagsToNamesString(allowedFileTypeFlags))

            // If source and destination file path are the same
            if (srcFileCanonicalPath == destFileCanonicalPath)
                return FileUtilsErrno.ERRNO_COPYING_OR_MOVING_FILE_TO_SAME_PATH.getError(mode + " " + label + "source file", srcFilePath, destFilePath)

            // If destination exists
            if (destFileType != FileType.NO_EXIST) {
                // If destination must not be overwritten
                if (!overwrite) {
                    return null
                }

                // If overwriteOnlyIfDestSameFileTypeAsSrc is enabled but destination file does not match source file type
                if (overwriteOnlyIfDestSameFileTypeAsSrc && destFileType != srcFileType)
                    return FileUtilsErrno.ERRNO_CANNOT_OVERWRITE_A_DIFFERENT_FILE_TYPE.getError(label + "source file", mode.lowercase(Locale.getDefault()), srcFilePath, destFilePath, destFileType.getName(), srcFileType.getName())

                // Delete the destination file
                error = deleteFile(label + "destination", destFilePath, true)
                if (error != null)
                    return error
            }

            // Copy or move source file to dest
            var copyFile = !moveFile

            // If moveFile is true
            if (moveFile) {
                // We first try to rename source file to destination file to save a copy operation in case both source and destination are on the same filesystem
                Logger.logVerbose(LOG_TAG, "Attempting to rename source to destination.")

                // https://cs.android.com/android/platform/superproject/+/android-11.0.0_r3:libcore/ojluni/src/main/java/java/io/UnixFileSystem.java;l=358
                // https://cs.android.com/android/platform/superproject/+/android-11.0.0_r3:libcore/luni/src/main/java/android/system/Os.java;l=512
                // Uses File.getPath() to get the path of source and destination and not the canonical path
                if (!srcFile.renameTo(destFile)) {
                    // If destination directory is a subdirectory of the source directory
                    // Copying is still allowed by copyDirectory() by excluding destination directory files
                    if (srcFileType == FileType.DIRECTORY && destFileCanonicalPath.startsWith(srcFileCanonicalPath + File.separator))
                        return FileUtilsErrno.ERRNO_CANNOT_MOVE_DIRECTORY_TO_SUB_DIRECTORY_OF_ITSELF.getError(label + "source directory", srcFilePath, destFilePath)

                    // If rename failed, then we copy
                    Logger.logVerbose(LOG_TAG, "Renaming " + label + "source file to destination failed, attempting to copy.")
                    copyFile = true
                }
            }

            // If moveFile is false or renameTo failed while moving
            if (copyFile) {
                Logger.logVerbose(LOG_TAG, "Attempting to copy source to destination.")

                // Create the dest file parent directory
                error = createParentDirectoryFile(label + "dest file parent", destFilePath)
                if (error != null)
                    return error

                if (srcFileType == FileType.DIRECTORY) {
                    // Will give runtime exceptions on android < 8 due to missing classes like java.nio.file.Path if org.apache.commons.io version > 2.5
                    org.apache.commons.io.FileUtils.copyDirectory(srcFile, destFile, true)
                } else if (srcFileType == FileType.SYMLINK) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        java.nio.file.Files.copy(srcFile.toPath(), destFile.toPath(), LinkOption.NOFOLLOW_LINKS, StandardCopyOption.REPLACE_EXISTING)
                    } else {
                        // read the target for the source file and create a symlink at dest
                        // source file metadata will be lost
                        error = createSymlinkFile(label + "dest", Os.readlink(srcFilePath), destFilePath)
                        if (error != null)
                            return error
                    }
                } else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        java.nio.file.Files.copy(srcFile.toPath(), destFile.toPath(), LinkOption.NOFOLLOW_LINKS, StandardCopyOption.REPLACE_EXISTING)
                    } else {
                        // Will give runtime exceptions on android < 8 due to missing classes like java.nio.file.Path if org.apache.commons.io version > 2.5
                        org.apache.commons.io.FileUtils.copyFile(srcFile, destFile, true)
                    }
                }
            }

            // If source file had to be moved
            if (moveFile) {
                // Delete the source file since copying would have succeeded
                error = deleteFile(label + "source", srcFilePath, true)
                if (error != null)
                    return error
            }

            Logger.logVerbose(LOG_TAG, "$mode successful.")
        } catch (e: Exception) {
            return FileUtilsErrno.ERRNO_COPYING_OR_MOVING_FILE_FAILED_WITH_EXCEPTION.getError(e, mode + " " + label + "file", srcFilePath, destFilePath, e.message)
        }

        return null
    }

    /**
     * Delete regular file at path.
     *
     * This function is a wrapper for [deleteFile].
     *
     * @param label The optional label for file to delete. This can optionally be `null`.
     * @param filePath The `path` for file to delete.
     * @param ignoreNonExistentFile The `boolean` that decides if it should be considered an
     *                              error if file to deleted doesn't exist.
     * @return Returns the `error` if deletion was not successful, otherwise `null`.
     */
    fun deleteRegularFile(label: String?, filePath: String?, ignoreNonExistentFile: Boolean): Error? {
        return deleteFile(label, filePath, ignoreNonExistentFile, false, FileType.REGULAR.getValue())
    }

    /**
     * Delete directory file at path.
     *
     * This function is a wrapper for [deleteFile].
     *
     * @param label The optional label for file to delete. This can optionally be `null`.
     * @param filePath The `path` for file to delete.
     * @param ignoreNonExistentFile The `boolean` that decides if it should be considered an
     *                              error if file to deleted doesn't exist.
     * @return Returns the `error` if deletion was not successful, otherwise `null`.
     */
    fun deleteDirectoryFile(label: String?, filePath: String?, ignoreNonExistentFile: Boolean): Error? {
        return deleteFile(label, filePath, ignoreNonExistentFile, false, FileType.DIRECTORY.getValue())
    }

    /**
     * Delete symlink file at path.
     *
     * This function is a wrapper for [deleteFile].
     *
     * @param label The optional label for file to delete. This can optionally be `null`.
     * @param filePath The `path` for file to delete.
     * @param ignoreNonExistentFile The `boolean` that decides if it should be considered an
     *                              error if file to deleted doesn't exist.
     * @return Returns the `error` if deletion was not successful, otherwise `null`.
     */
    fun deleteSymlinkFile(label: String?, filePath: String?, ignoreNonExistentFile: Boolean): Error? {
        return deleteFile(label, filePath, ignoreNonExistentFile, false, FileType.SYMLINK.getValue())
    }

    /**
     * Delete socket file at path.
     *
     * This function is a wrapper for [deleteFile].
     *
     * @param label The optional label for file to delete. This can optionally be `null`.
     * @param filePath The `path` for file to delete.
     * @param ignoreNonExistentFile The `boolean` that decides if it should be considered an
     *                              error if file to deleted doesn't exist.
     * @return Returns the `error` if deletion was not successful, otherwise `null`.
     */
    fun deleteSocketFile(label: String?, filePath: String?, ignoreNonExistentFile: Boolean): Error? {
        return deleteFile(label, filePath, ignoreNonExistentFile, false, FileType.SOCKET.getValue())
    }

    /**
     * Delete regular, directory or symlink file at path.
     *
     * This function is a wrapper for [deleteFile].
     *
     * @param label The optional label for file to delete. This can optionally be `null`.
     * @param filePath The `path` for file to delete.
     * @param ignoreNonExistentFile The `boolean` that decides if it should be considered an
     *                              error if file to deleted doesn't exist.
     * @return Returns the `error` if deletion was not successful, otherwise `null`.
     */
    fun deleteFile(label: String?, filePath: String?, ignoreNonExistentFile: Boolean): Error? {
        return deleteFile(label, filePath, ignoreNonExistentFile, false, FileTypes.FILE_TYPE_NORMAL_FLAGS)
    }

    /**
     * Delete file at path.
     *
     * The `filePath` must be the canonical path to the file to be deleted since symlinks will
     * not be followed.
     * If the `filePath` is a canonical path to a directory, then any symlink files found under
     * the directory will be deleted, but not their targets.
     *
     * @param label The optional label for file to delete. This can optionally be `null`.
     * @param filePath The `path` for file to delete.
     * @param ignoreNonExistentFile The `boolean` that decides if it should be considered an
     *                              error if file to deleted doesn't exist.
     * @param ignoreWrongFileType The `boolean` that decides if it should be considered an
     *                              error if file type is not one from `allowedFileTypeFlags`.
     * @param allowedFileTypeFlags The flags that are matched against the file's [FileType] to
     *                             see if it should be deleted or not. This is a safety measure to
     *                             prevent accidental deletion of the wrong type of file, like a
     *                             directory instead of a regular file. You can pass
     *                             [FileTypes.FILE_TYPE_ANY_FLAGS] to allow deletion of any file type.
     * @return Returns the `error` if deletion was not successful, otherwise `null`.
     */
    fun deleteFile(labelParam: String?, filePath: String?, ignoreNonExistentFile: Boolean, ignoreWrongFileType: Boolean, allowedFileTypeFlags: Int): Error? {
        var label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "file path", "deleteFile")

        try {
            val file = File(filePath)
            var fileType = getFileType(filePath, false)

            Logger.logVerbose(LOG_TAG, "Processing delete of " + label + "file at path \"" + filePath + "\" of type \"" + fileType.getName() + "\"")

            // If file does not exist
            if (fileType == FileType.NO_EXIST) {
                // If delete is to be ignored if file does not exist
                if (ignoreNonExistentFile)
                    return null
                else {
                    // Else return with error
                    label += "file meant to be deleted"
                    return FileUtilsErrno.ERRNO_FILE_NOT_FOUND_AT_PATH.getError(label, filePath).setLabel(label)
                }
            }

            // If the file type of the file does not exist in the allowedFileTypeFlags
            if ((allowedFileTypeFlags and fileType.getValue()) <= 0) {
                // If wrong file type is to be ignored
                if (ignoreWrongFileType) {
                    Logger.logVerbose(LOG_TAG, "Ignoring deletion of " + label + "file at path \"" + filePath + "\" of type \"" + fileType.getName() + "\" not matching allowed file types: " + FileTypes.convertFileTypeFlagsToNamesString(allowedFileTypeFlags))
                    return null
                }

                // Else return with error
                return FileUtilsErrno.ERRNO_FILE_NOT_AN_ALLOWED_FILE_TYPE.getError(label + "file meant to be deleted", filePath, fileType.getName(), FileTypes.convertFileTypeFlagsToNamesString(allowedFileTypeFlags))
            }

            Logger.logVerbose(LOG_TAG, "Deleting " + label + "file at path \"" + filePath + "\"")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                /*
                 * Try to use {@link SecureDirectoryStream} if available for safer directory
                 * deletion, it should be available for android >= 8.0
                 * https://guava.dev/releases/24.1-jre/api/docs/com/google/common/io/MoreFiles.html#deleteRecursively-java.nio.file.Path-com.google.common.io.RecursiveDeleteOption...-
                 * https://github.com/google/guava/issues/365
                 * https://cs.android.com/android/platform/superproject/+/android-11.0.0_r3:libcore/ojluni/src/main/java/sun/nio/fs/UnixSecureDirectoryStream.java
                 *
                 * MoreUtils is marked with the @Beta annotation so the API may be removed in
                 * future but has been there for a few years now.
                 *
                 * If an exception is thrown, the exception message might not contain the full errors.
                 * Individual failures get added to suppressed throwables which can be extracted
                 * from the exception object by calling `Throwable[] getSuppressed()`. So just logging
                 * the exception message and stacktrace may not be enough, the suppressed throwables
                 * need to be logged as well, which the Logger class does if they are found in the
                 * exception added to the Error that's returned by this function.
                 * https://github.com/google/guava/blob/v30.1.1/guava/src/com/google/common/io/MoreFiles.java#L775
                 */
                @Suppress("UnstableApiUsage")
                com.google.common.io.MoreFiles.deleteRecursively(file.toPath(), RecursiveDeleteOption.ALLOW_INSECURE)
            } else {
                if (fileType == FileType.DIRECTORY) {
                    // deleteDirectory() instead of forceDelete() gets the files list first instead of walking directory tree, so seems safer
                    // Will give runtime exceptions on android < 8 due to missing classes like java.nio.file.Path if org.apache.commons.io version > 2.5
                    org.apache.commons.io.FileUtils.deleteDirectory(file)
                } else {
                    // Will give runtime exceptions on android < 8 due to missing classes like java.nio.file.Path if org.apache.commons.io version > 2.5
                    org.apache.commons.io.FileUtils.forceDelete(file)
                }
            }

            // If file still exists after deleting it
            fileType = getFileType(filePath, false)
            if (fileType != FileType.NO_EXIST)
                return FileUtilsErrno.ERRNO_FILE_STILL_EXISTS_AFTER_DELETING.getError(label + "file meant to be deleted", filePath)
        } catch (e: Exception) {
            return FileUtilsErrno.ERRNO_DELETING_FILE_FAILED_WITH_EXCEPTION.getError(e, label + "file", filePath, e.message)
        }

        return null
    }

    /**
     * Clear contents of directory at path without deleting the directory. If directory does not exist
     * it will be created automatically.
     *
     * This function is a wrapper for
     * [clearDirectory].
     *
     * @param filePath The `path` for directory to clear.
     * @return Returns the `error` if clearing was not successful, otherwise `null`.
     */
    fun clearDirectory(filePath: String?): Error? {
        return clearDirectory(null, filePath)
    }

    /**
     * Clear contents of directory at path without deleting the directory. If directory does not exist
     * it will be created automatically.
     *
     * The `filePath` must be the canonical path to a directory since symlinks will not be followed.
     * Any symlink files found under the directory will be deleted, but not their targets.
     *
     * @param label The optional label for directory to clear. This can optionally be `null`.
     * @param filePath The `path` for directory to clear.
     * @return Returns the `error` if clearing was not successful, otherwise `null`.
     */
    fun clearDirectory(labelParam: String?, filePath: String?): Error? {
        var label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "file path", "clearDirectory")

        val error: Error?

        try {
            Logger.logVerbose(LOG_TAG, "Clearing " + label + "directory at path \"" + filePath + "\"")

            val file = File(filePath)
            val fileType = getFileType(filePath, false)

            // If file exists but not a directory file
            if (fileType != FileType.NO_EXIST && fileType != FileType.DIRECTORY) {
                return FileUtilsErrno.ERRNO_NON_DIRECTORY_FILE_FOUND.getError(label + "directory", filePath).setLabel(label + "directory")
            }

            // If directory exists, clear its contents
            if (fileType == FileType.DIRECTORY) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    /* If an exception is thrown, the exception message might not contain the full errors.
                     * Individual failures get added to suppressed throwables. */
                    @Suppress("UnstableApiUsage")
                    com.google.common.io.MoreFiles.deleteDirectoryContents(file.toPath(), RecursiveDeleteOption.ALLOW_INSECURE)
                } else {
                    // Will give runtime exceptions on android < 8 due to missing classes like java.nio.file.Path if org.apache.commons.io version > 2.5
                    org.apache.commons.io.FileUtils.cleanDirectory(File(filePath))
                }
            } else {
                // Else create it
                error = createDirectoryFile(label, filePath)
                if (error != null)
                    return error
            }
        } catch (e: Exception) {
            return FileUtilsErrno.ERRNO_CLEARING_DIRECTORY_FAILED_WITH_EXCEPTION.getError(e, label + "directory", filePath, e.message)
        }

        return null
    }

    /**
     * Delete files under a directory older than x days.
     *
     * The `filePath` must be the canonical path to a directory since symlinks will not be followed.
     * Any symlink files found under the directory will be deleted, but not their targets.
     *
     * @param label The optional label for directory to clear. This can optionally be `null`.
     * @param filePath The `path` for directory to clear.
     * @param dirFilter  The optional filter to apply when finding subdirectories.
     *                   If this parameter is `null`, subdirectories will not be included in the
     *                   search. Use TrueFileFilter.INSTANCE to match all directories.
     * @param days The x amount of days before which files should be deleted. This must be `>=0`.
     * @param ignoreNonExistentFile The `boolean` that decides if it should be considered an
     *                              error if file to deleted doesn't exist.
     * @param allowedFileTypeFlags The flags that are matched against the file's [FileType] to
     *                             see if it should be deleted or not. This is a safety measure to
     *                             prevent accidental deletion of the wrong type of file, like a
     *                             directory instead of a regular file. You can pass
     *                             [FileTypes.FILE_TYPE_ANY_FLAGS] to allow deletion of any file type.
     * @return Returns the `error` if deleting was not successful, otherwise `null`.
     */
    fun deleteFilesOlderThanXDays(labelParam: String?, filePath: String?, dirFilter: IOFileFilter?, days: Int, ignoreNonExistentFile: Boolean, allowedFileTypeFlags: Int): Error? {
        var label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "file path", "deleteFilesOlderThanXDays")
        if (days < 0) return FunctionErrno.ERRNO_INVALID_PARAMETER.getError(label + "days", "deleteFilesOlderThanXDays", " It must be >= 0.")

        var error: Error?

        try {
            Logger.logVerbose(LOG_TAG, "Deleting files under " + label + "directory at path \"" + filePath + "\" older than " + days + " days")

            val file = File(filePath)
            val fileType = getFileType(filePath, false)

            // If file exists but not a directory file
            if (fileType != FileType.NO_EXIST && fileType != FileType.DIRECTORY) {
                return FileUtilsErrno.ERRNO_NON_DIRECTORY_FILE_FOUND.getError(label + "directory", filePath).setLabel(label + "directory")
            }

            // If file does not exist
            if (fileType == FileType.NO_EXIST) {
                // If delete is to be ignored if file does not exist
                if (ignoreNonExistentFile)
                    return null
                else {
                    // Else return with error
                    label += "directory under which files had to be deleted"
                    return FileUtilsErrno.ERRNO_FILE_NOT_FOUND_AT_PATH.getError(label, filePath).setLabel(label)
                }
            }

            // TODO: Use FileAttributes with support for atime (default), mtime, ctime. Add regex for ignoring file and dir absolute paths.
            // FIXME: iterateFiles() does not return subdirectories even with TrueFileFilter for file and dir.
            // FIXME: Empty directories remain

            // If directory exists, delete its contents
            val calendar = Calendar.getInstance()
            calendar.add(Calendar.DATE, -days)
            // AgeFileFilter seems to apply to symlink destination timestamp instead of symlink file itself
            val filesToDelete = org.apache.commons.io.FileUtils.iterateFiles(file, AgeFileFilter(calendar.time), dirFilter)
            while (filesToDelete.hasNext()) {
                val subFile = filesToDelete.next()
                error = deleteFile(label + " directory sub", subFile.absolutePath, true, true, allowedFileTypeFlags)
                if (error != null)
                    return error
            }
        } catch (e: Exception) {
            return FileUtilsErrno.ERRNO_DELETING_FILES_OLDER_THAN_X_DAYS_FAILED_WITH_EXCEPTION.getError(e, label + "directory", filePath, days, e.message)
        }

        return null
    }

    /**
     * Read a text [String] from file at path with a specific [Charset] into `dataString`.
     *
     * @param label The optional label for file to read. This can optionally be `null`.
     * @param filePath The `path` for file to read.
     * @param charset The [Charset] of the file. If this is `null`,
     *                then default [Charset] will be used.
     * @param dataStringBuilder The `StringBuilder` to read data into.
     * @param ignoreNonExistentFile The `boolean` that decides if it should be considered an
     *                              error if file to read doesn't exist.
     * @return Returns the `error` if reading was not successful, otherwise `null`.
     */
    fun readTextFromFile(labelParam: String?, filePath: String?, charsetParam: Charset?, dataStringBuilder: StringBuilder, ignoreNonExistentFile: Boolean): Error? {
        var label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "file path", "readStringFromFile")

        Logger.logVerbose(LOG_TAG, "Reading text from " + label + "file at path \"" + filePath + "\"")

        var error: Error?

        val fileType = getFileType(filePath, false)

        // If file exists but not a regular file
        if (fileType != FileType.NO_EXIST && fileType != FileType.REGULAR) {
            return FileUtilsErrno.ERRNO_NON_REGULAR_FILE_FOUND.getError(label + "file", filePath).setLabel(label + "file")
        }

        // If file does not exist
        if (fileType == FileType.NO_EXIST) {
            // If reading is to be ignored if file does not exist
            if (ignoreNonExistentFile)
                return null
            else {
                // Else return with error
                label += "file meant to be read"
                return FileUtilsErrno.ERRNO_FILE_NOT_FOUND_AT_PATH.getError(label, filePath).setLabel(label)
            }
        }

        val charset = charsetParam ?: Charset.defaultCharset()

        // Check if charset is supported
        error = isCharsetSupported(charset)
        if (error != null)
            return error

        var fileInputStream: FileInputStream? = null
        var bufferedReader: BufferedReader? = null
        try {
            // Read text from file
            fileInputStream = FileInputStream(filePath)
            bufferedReader = BufferedReader(InputStreamReader(fileInputStream, charset))

            var firstLine = true
            while (true) {
                val receiveString = bufferedReader.readLine() ?: break
                if (!firstLine) dataStringBuilder.append("\n") else firstLine = false
                dataStringBuilder.append(receiveString)
            }

            Logger.logVerbose(LOG_TAG, Logger.getMultiLineLogStringEntry("String", DataUtils.getTruncatedCommandOutput(dataStringBuilder.toString(), Logger.LOGGER_ENTRY_MAX_SAFE_PAYLOAD, true, false, true), "-"))
        } catch (e: Exception) {
            return FileUtilsErrno.ERRNO_READING_TEXT_FROM_FILE_FAILED_WITH_EXCEPTION.getError(e, label + "file", filePath, e.message)
        } finally {
            closeCloseable(fileInputStream)
            closeCloseable(bufferedReader)
        }

        return null
    }

    class ReadSerializableObjectResult internal constructor(
        val error: Error?,
        val serializableObject: Serializable?
    )

    /**
     * Read a [Serializable] object from file at path.
     *
     * @param label The optional label for file to read. This can optionally be `null`.
     * @param filePath The `path` for file to read.
     * @param readObjectType The [Class] of the object.
     * @param ignoreNonExistentFile The `boolean` that decides if it should be considered an
     *                              error if file to read doesn't exist.
     * @return Returns the `error` if reading was not successful, otherwise `null`.
     */
    fun <T : Serializable> readSerializableObjectFromFile(labelParam: String?, filePath: String?, readObjectType: Class<T>, ignoreNonExistentFile: Boolean): ReadSerializableObjectResult {
        var label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return ReadSerializableObjectResult(FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "file path", "readSerializableObjectFromFile"), null)

        Logger.logVerbose(LOG_TAG, "Reading serializable object from " + label + "file at path \"" + filePath + "\"")

        val fileType = getFileType(filePath, false)

        // If file exists but not a regular file
        if (fileType != FileType.NO_EXIST && fileType != FileType.REGULAR) {
            return ReadSerializableObjectResult(FileUtilsErrno.ERRNO_NON_REGULAR_FILE_FOUND.getError(label + "file", filePath).setLabel(label + "file"), null)
        }

        // If file does not exist
        if (fileType == FileType.NO_EXIST) {
            // If reading is to be ignored if file does not exist
            if (ignoreNonExistentFile)
                return ReadSerializableObjectResult(null, null)
            else {
                // Else return with error
                label += "file meant to be read"
                return ReadSerializableObjectResult(FileUtilsErrno.ERRNO_FILE_NOT_FOUND_AT_PATH.getError(label, filePath).setLabel(label), null)
            }
        }

        var fileInputStream: FileInputStream? = null
        var objectInputStream: ObjectInputStream? = null
        val serializableObject: T?
        try {
            // Read serializable object from file
            fileInputStream = FileInputStream(filePath)
            objectInputStream = ObjectInputStream(fileInputStream)
            //serializableObject = (T) objectInputStream.readObject();
            serializableObject = readObjectType.cast(objectInputStream.readObject())

            //Logger.logVerbose(LOG_TAG, Logger.getMultiLineLogStringEntry("String", DataUtils.getTruncatedCommandOutput(dataStringBuilder.toString(), Logger.LOGGER_ENTRY_MAX_SAFE_PAYLOAD, true, false, true), "-"));
        } catch (e: Exception) {
            return ReadSerializableObjectResult(FileUtilsErrno.ERRNO_READING_SERIALIZABLE_OBJECT_TO_FILE_FAILED_WITH_EXCEPTION.getError(e, label + "file", filePath, e.message), null)
        } finally {
            closeCloseable(fileInputStream)
            closeCloseable(objectInputStream)
        }

        return ReadSerializableObjectResult(null, serializableObject)
    }

    /**
     * Write text `dataString` with a specific [Charset] to file at path.
     *
     * @param label The optional label for file to write. This can optionally be `null`.
     * @param filePath The `path` for file to write.
     * @param charset The [Charset] of the `dataString`. If this is `null`,
     *                then default [Charset] will be used.
     * @param dataString The data to write to file.
     * @param append The `boolean` that decides if file should be appended to or not.
     * @return Returns the `error` if writing was not successful, otherwise `null`.
     */
    fun writeTextToFile(labelParam: String?, filePath: String?, charsetParam: Charset?, dataString: String?, append: Boolean): Error? {
        var label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "file path", "writeStringToFile")

        Logger.logVerbose(LOG_TAG, Logger.getMultiLineLogStringEntry("Writing text to " + label + "file at path \"" + filePath + "\"", DataUtils.getTruncatedCommandOutput(dataString, Logger.LOGGER_ENTRY_MAX_SAFE_PAYLOAD, true, false, true), "-"))

        val error: Error?

        error = preWriteToFile(label, filePath)
        if (error != null)
            return error

        val charset = charsetParam ?: Charset.defaultCharset()

        // Check if charset is supported
        val charsetError = isCharsetSupported(charset)
        if (charsetError != null)
            return charsetError

        var fileOutputStream: FileOutputStream? = null
        var bufferedWriter: BufferedWriter? = null
        try {
            // Write text to file
            fileOutputStream = FileOutputStream(filePath, append)
            bufferedWriter = BufferedWriter(OutputStreamWriter(fileOutputStream, charset))

            bufferedWriter.write(dataString)
            bufferedWriter.flush()
        } catch (e: Exception) {
            return FileUtilsErrno.ERRNO_WRITING_TEXT_TO_FILE_FAILED_WITH_EXCEPTION.getError(e, label + "file", filePath, e.message)
        } finally {
            closeCloseable(fileOutputStream)
            closeCloseable(bufferedWriter)
        }

        return null
    }

    /**
     * Write the [Serializable] `serializableObject` to file at path.
     *
     * @param label The optional label for file to write. This can optionally be `null`.
     * @param filePath The `path` for file to write.
     * @param serializableObject The object to write to file.
     * @return Returns the `error` if writing was not successful, otherwise `null`.
     */
    fun <T : Serializable> writeSerializableObjectToFile(labelParam: String?, filePath: String?, serializableObject: T): Error? {
        val label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "file path", "writeSerializableObjectToFile")

        Logger.logVerbose(LOG_TAG, "Writing serializable object to " + label + "file at path \"" + filePath + "\"")

        val error: Error?

        error = preWriteToFile(label, filePath)
        if (error != null)
            return error

        var fileOutputStream: FileOutputStream? = null
        var objectOutputStream: ObjectOutputStream? = null
        try {
            // Write serializable object to file
            fileOutputStream = FileOutputStream(filePath)
            objectOutputStream = ObjectOutputStream(fileOutputStream)

            objectOutputStream.writeObject(serializableObject)
            objectOutputStream.flush()
        } catch (e: Exception) {
            return FileUtilsErrno.ERRNO_WRITING_SERIALIZABLE_OBJECT_TO_FILE_FAILED_WITH_EXCEPTION.getError(e, label + "file", filePath, e.message)
        } finally {
            closeCloseable(fileOutputStream)
            closeCloseable(objectOutputStream)
        }

        return null
    }

    private fun preWriteToFile(label: String, filePath: String): Error? {
        val error: Error?

        val fileType = getFileType(filePath, false)

        // If file exists but not a regular file
        if (fileType != FileType.NO_EXIST && fileType != FileType.REGULAR) {
            return FileUtilsErrno.ERRNO_NON_REGULAR_FILE_FOUND.getError(label + "file", filePath).setLabel(label + "file")
        }

        // Create the file parent directory
        error = createParentDirectoryFile(label + "file parent", filePath)
        if (error != null)
            return error

        return null
    }

    /**
     * Check if a specific [Charset] is supported.
     *
     * @param charset The [Charset] to check.
     * @return Returns the `error` if charset is not supported or failed to check it, otherwise `null`.
     */
    fun isCharsetSupported(charset: Charset?): Error? {
        if (charset == null) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError("charset", "isCharsetSupported")

        try {
            if (!Charset.isSupported(charset.name())) {
                return FileUtilsErrno.ERRNO_UNSUPPORTED_CHARSET.getError(charset.name())
            }
        } catch (e: Exception) {
            return FileUtilsErrno.ERRNO_CHECKING_IF_CHARSET_SUPPORTED_FAILED.getError(e, charset.name(), e.message)
        }

        return null
    }

    /**
     * Close a [Closeable] object if not `null` and ignore any exceptions raised.
     *
     * @param closeable The [Closeable] object to close.
     */
    fun closeCloseable(closeable: Closeable?) {
        if (closeable != null) {
            try {
                closeable.close()
            } catch (e: IOException) {
                // ignore
            }
        }
    }

    /**
     * Set permissions for file at path. Existing permission outside the `permissionsToSet`
     * will be removed.
     *
     * @param filePath The `path` for file to set permissions to.
     * @param permissionsToSet The 3 character string that contains the "r", "w", "x" or "-" in-order.
     */
    fun setFilePermissions(filePath: String?, permissionsToSet: String?) {
        setFilePermissions(null, filePath, permissionsToSet)
    }

    /**
     * Set permissions for file at path. Existing permission outside the `permissionsToSet`
     * will be removed.
     *
     * @param label The optional label for the file. This can optionally be `null`.
     * @param filePath The `path` for file to set permissions to.
     * @param permissionsToSet The 3 character string that contains the "r", "w", "x" or "-" in-order.
     */
    fun setFilePermissions(labelParam: String?, filePath: String?, permissionsToSet: String?) {
        val label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return

        if (!isValidPermissionString(permissionsToSet)) {
            Logger.logError(LOG_TAG, "Invalid permissionsToSet passed to setFilePermissions: \"$permissionsToSet\"")
            return
        }

        val permissions = permissionsToSet ?: return
        val file = File(filePath)

        if (permissions.contains("r")) {
            if (!file.canRead()) {
                Logger.logVerbose(LOG_TAG, "Setting read permissions for " + label + "file at path \"" + filePath + "\"")
                file.setReadable(true)
            }
        } else {
            if (file.canRead()) {
                Logger.logVerbose(LOG_TAG, "Removing read permissions for " + label + "file at path \"" + filePath + "\"")
                file.setReadable(false)
            }
        }

        if (permissions.contains("w")) {
            if (!file.canWrite()) {
                Logger.logVerbose(LOG_TAG, "Setting write permissions for " + label + "file at path \"" + filePath + "\"")
                file.setWritable(true)
            }
        } else {
            if (file.canWrite()) {
                Logger.logVerbose(LOG_TAG, "Removing write permissions for " + label + "file at path \"" + filePath + "\"")
                file.setWritable(false)
            }
        }

        if (permissions.contains("x")) {
            if (!file.canExecute()) {
                Logger.logVerbose(LOG_TAG, "Setting execute permissions for " + label + "file at path \"" + filePath + "\"")
                file.setExecutable(true)
            }
        } else {
            if (file.canExecute()) {
                Logger.logVerbose(LOG_TAG, "Removing execute permissions for " + label + "file at path \"" + filePath + "\"")
                file.setExecutable(false)
            }
        }
    }

    /**
     * Set missing permissions for file at path. Existing permission outside the `permissionsToSet`
     * will not be removed.
     *
     * @param filePath The `path` for file to set permissions to.
     * @param permissionsToSet The 3 character string that contains the "r", "w", "x" or "-" in-order.
     */
    fun setMissingFilePermissions(filePath: String?, permissionsToSet: String?) {
        setMissingFilePermissions(null, filePath, permissionsToSet)
    }

    /**
     * Set missing permissions for file at path. Existing permission outside the `permissionsToSet`
     * will not be removed.
     *
     * @param label The optional label for the file. This can optionally be `null`.
     * @param filePath The `path` for file to set permissions to.
     * @param permissionsToSet The 3 character string that contains the "r", "w", "x" or "-" in-order.
     */
    fun setMissingFilePermissions(labelParam: String?, filePath: String?, permissionsToSet: String?) {
        val label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return

        if (!isValidPermissionString(permissionsToSet)) {
            Logger.logError(LOG_TAG, "Invalid permissionsToSet passed to setMissingFilePermissions: \"$permissionsToSet\"")
            return
        }

        val permissions = permissionsToSet ?: return
        val file = File(filePath)

        if (permissions.contains("r") && !file.canRead()) {
            Logger.logVerbose(LOG_TAG, "Setting missing read permissions for " + label + "file at path \"" + filePath + "\"")
            file.setReadable(true)
        }

        if (permissions.contains("w") && !file.canWrite()) {
            Logger.logVerbose(LOG_TAG, "Setting missing write permissions for " + label + "file at path \"" + filePath + "\"")
            file.setWritable(true)
        }

        if (permissions.contains("x") && !file.canExecute()) {
            Logger.logVerbose(LOG_TAG, "Setting missing execute permissions for " + label + "file at path \"" + filePath + "\"")
            file.setExecutable(true)
        }
    }

    /**
     * Checking missing permissions for file at path.
     *
     * @param filePath The `path` for file to check permissions for.
     * @param permissionsToCheck The 3 character string that contains the "r", "w", "x" or "-" in-order.
     * @param ignoreIfNotExecutable The `boolean` that decides if missing executable permission
     *                              error is to be ignored.
     * @return Returns the `error` if validating permissions failed, otherwise `null`.
     */
    fun checkMissingFilePermissions(filePath: String?, permissionsToCheck: String?, ignoreIfNotExecutable: Boolean): Error? {
        return checkMissingFilePermissions(null, filePath, permissionsToCheck, ignoreIfNotExecutable)
    }

    /**
     * Checking missing permissions for file at path.
     *
     * @param label The optional label for the file. This can optionally be `null`.
     * @param filePath The `path` for file to check permissions for.
     * @param permissionsToCheck The 3 character string that contains the "r", "w", "x" or "-" in-order.
     * @param ignoreIfNotExecutable The `boolean` that decides if missing executable permission
     *                              error is to be ignored.
     * @return Returns the `error` if validating permissions failed, otherwise `null`.
     */
    fun checkMissingFilePermissions(labelParam: String?, filePath: String?, permissionsToCheck: String?, ignoreIfNotExecutable: Boolean): Error? {
        val label = if (labelParam.isNullOrEmpty()) "" else "$labelParam "
        if (filePath.isNullOrEmpty()) return FunctionErrno.ERRNO_NULL_OR_EMPTY_PARAMETER.getError(label + "file path", "checkMissingFilePermissions")

        if (!isValidPermissionString(permissionsToCheck)) {
            Logger.logError(LOG_TAG, "Invalid permissionsToCheck passed to checkMissingFilePermissions: \"$permissionsToCheck\"")
            return FileUtilsErrno.ERRNO_INVALID_FILE_PERMISSIONS_STRING_TO_CHECK.getError()
        }

        val permissions = permissionsToCheck ?: return FileUtilsErrno.ERRNO_INVALID_FILE_PERMISSIONS_STRING_TO_CHECK.getError()
        val file = File(filePath)

        // If file is not readable
        if (permissions.contains("r") && !file.canRead()) {
            return FileUtilsErrno.ERRNO_FILE_NOT_READABLE.getError(label + "file", filePath).setLabel(label + "file")
        }

        // If file is not writable
        if (permissions.contains("w") && !file.canWrite()) {
            return FileUtilsErrno.ERRNO_FILE_NOT_WRITABLE.getError(label + "file", filePath).setLabel(label + "file")
        } else if (permissions.contains("x") && !file.canExecute() && !ignoreIfNotExecutable) {
            // If file is not executable
            // This canExecute() will give "avc: granted { execute }" warnings for target sdk 29
            return FileUtilsErrno.ERRNO_FILE_NOT_EXECUTABLE.getError(label + "file", filePath).setLabel(label + "file")
        }

        return null
    }

    /**
     * Checks whether string exactly matches the 3 character permission string that
     * contains the "r", "w", "x" or "-" in-order.
     *
     * @param string The [String] to check.
     * @return Returns `true` if string exactly matches a permission string, otherwise `false`.
     */
    fun isValidPermissionString(string: String?): Boolean {
        if (string.isNullOrEmpty()) return false
        return Pattern.compile("^([r-])[w-][x-]$", 0).matcher(string).matches()
    }

    /**
     * Get a [Error] that contains a shorter version of [Errno] message.
     *
     * @param error The original [Error] returned by one of the [FileUtils] functions.
     * @return Returns the shorter [Error] if one exists, otherwise original `error`.
     */
    fun getShortFileUtilsError(error: Error): Error {
        val type = error.getType()
        if (FileUtilsErrno.TYPE != type) return error

        val shortErrno = FileUtilsErrno.ERRNO_SHORT_MAPPING[Errno.valueOf(type, error.getCode())]
            ?: return error

        val throwables = error.getThrowablesList()
        return if (throwables.isEmpty())
            shortErrno.getError(DataUtils.getDefaultIfNull(error.getLabel(), "file"))
        else
            shortErrno.getError(throwables, error.getLabel(), "file")
    }

    /**
     * Get file dirname for file at `filePath`.
     *
     * @param filePath The `path` for file.
     * @return Returns the file dirname if not `null`.
     */
    fun getFileDirname(filePath: String?): String? {
        if (filePath.isNullOrEmpty()) return null
        val lastSlash = filePath.lastIndexOf('/')
        return if (lastSlash == -1) null else filePath.substring(0, lastSlash)
    }

    /**
     * Get file basename for file at `filePath`.
     *
     * @param filePath The `path` for file.
     * @return Returns the file basename if not `null`.
     */
    fun getFileBasename(filePath: String?): String? {
        if (filePath.isNullOrEmpty()) return null
        val lastSlash = filePath.lastIndexOf('/')
        return if (lastSlash == -1) filePath else filePath.substring(lastSlash + 1)
    }

    /**
     * Get file basename for file at `filePath` without extension.
     *
     * @param filePath The `path` for file.
     * @return Returns the file basename without extension if not `null`.
     */
    fun getFileBasenameWithoutExtension(filePath: String?): String? {
        val fileBasename = getFileBasename(filePath)
        if (fileBasename.isNullOrEmpty()) return null
        val lastDot = fileBasename.lastIndexOf('.')
        return if (lastDot == -1) fileBasename else fileBasename.substring(0, lastDot)
    }

}
