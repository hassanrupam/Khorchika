# DataStore reads its protobuf fields by name, so shrinking them makes the release build crash at launch.
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
    <fields>;
}
