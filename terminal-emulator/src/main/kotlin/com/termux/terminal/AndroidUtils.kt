package com.termux.terminal

import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.util.Properties
import java.util.regex.Pattern

object AndroidUtils {

    /**
     * Get system properties as [Properties] from `/system/bin/getprop` command output
     * that reads the `/system/build.prop` file.
     *
     * Sourced from https://github.com/termux/termux-app/blob/30ebb2dee381d292ade0f2868cfde0f9f20b89fe/termux-shared/src/main/java/com/termux/shared/android/AndroidUtils.java#L170.
     */
    fun getSystemProperties(logTag: String): Properties {
        val systemProperties = Properties()

        // getprop commands returns values in the format `[key]: [value]`
        // Regex matches string starting with a literal `[`,
        // followed by one or more characters that do not match a closing square bracket as the key,
        // followed by a literal `]: [`,
        // followed by one or more characters as the value,
        // followed by string ending with literal `]`
        // multiline values will be ignored
        val propertiesPattern = Pattern.compile("^\\[([^]]+)]: \\[(.+)]$")

        try {
            val process = ProcessBuilder()
                .command("/system/bin/getprop")
                .redirectErrorStream(true)
                .start()

            val inputStream = process.inputStream
            BufferedReader(InputStreamReader(inputStream)).use { bufferedReader ->
                while (true) {
                    val line = bufferedReader.readLine() ?: break
                    val matcher = propertiesPattern.matcher(line)
                    if (matcher.matches()) {
                        val key = matcher.group(1)
                        val value = matcher.group(2)
                        if (key != null && value != null && key.isNotEmpty() && value.isNotEmpty())
                            systemProperties.put(key, value)
                    }
                }
            }

            process.destroy()
        } catch (e: IOException) {
            Logger.logStackTraceWithMessage(null, logTag, "Failed to get run \"/system/bin/getprop\" to get system properties.", e)
        }

        //for (String key : systemProperties.stringPropertyNames()) {
        //    Logger.logVerbose(null, logTag, key + ": " +  systemProperties.get(key));
        //}

        return systemProperties
    }
}
