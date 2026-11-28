# The serialization runtime ships its own consumer rules. Preserve this app's model
# serializers and companion entry points used by the JSON manifest and local history.
-keep,allowoptimization class io.github.kazewwk.xapkinstaller.**$$serializer { *; }
-keepclassmembers class io.github.kazewwk.xapkinstaller.** {
    ** Companion;
}
-keepclassmembers class io.github.kazewwk.xapkinstaller.**$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}
