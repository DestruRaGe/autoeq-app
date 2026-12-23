# kotlinx.serialization — čuvaju se generisani serializeri za modele podataka
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class rs.skrivan.autoeq.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class rs.skrivan.autoeq.**$$serializer { *; }
