# Se optimiza y se quita lo que no se usa, pero sin cambiar nombres: el código es público y así
# los fallos se leen y el estado guardado sigue valiendo entre versiones.
-dontobfuscate

# Accede a campos por su posición en memoria.
-keep class org.lsposed.hiddenapibypass.** { *; }
