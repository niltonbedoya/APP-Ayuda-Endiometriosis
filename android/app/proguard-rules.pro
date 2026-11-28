# kotlinx.serialization keeps generated serializers via its own consumer rules.

# SQLCipher's native library calls back into its Java classes by name (JNI), which R8 cannot see.
-keep class net.zetetic.database.** { *; }
