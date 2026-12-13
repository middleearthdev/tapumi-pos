# kotlinx.serialization and Room ship their own consumer rules.
# argon2kt ships none and is reached through JNI; obfuscating it would break offline PIN checks.
-keep class com.lambdapioneer.argon2kt.** { *; }
