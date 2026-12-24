# Control AirPods para Android

App Android para cambiar el modo de escucha (Desactivado, Ambiente, Adaptativo y Cancelación) y ver la batería de unos AirPods Pro, incluidas copias que usan el mismo canal de control. No necesita root por sí misma, pero la conexión depende de la versión de Android.

> **Versión de prueba.** Todavía no se ha confirmado con audífonos reales.

## Instalar

1. En el dispositivo Android, abre [Releases](https://github.com/JUANJOPROGRAM/AirPodsControllerAndroid/releases) y descarga el archivo `.apk` más reciente.
2. Ábrelo y permite instalar desde esa fuente si Android lo pide.
3. Empareja los audífonos en los ajustes de Bluetooth y abre **Control AirPods**.

## Si no conecta

Pulsa **Ejecutar diagnóstico** y después **Compartir informe**. El informe oculta la dirección Bluetooth completa y el contenido de los paquetes con nombre o número de serie.

## Privacidad

La app no tiene permiso de Internet: no envía datos a ningún sitio.

## Compilar

Necesita JDK 21 y el SDK de Android 36.

```
./gradlew testDebugUnitTest assembleDebug
```

## Créditos

Los datos del protocolo AAP proceden de la documentación pública de [LibrePods](https://github.com/librepods-org/librepods) y [AAP-Protocol-Definition](https://github.com/tyalie/AAP-Protocol-Defintion). Proyecto sin relación con Apple; AirPods es una marca de Apple Inc.
