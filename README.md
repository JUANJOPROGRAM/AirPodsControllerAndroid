# Control AirPods para Android

App Android para unos AirPods Pro, incluidas copias que usan el mismo canal de control: modo de escucha (Desactivado, Ambiente, Adaptativo y Cancelación), batería, ecualizador, volumen de cada audífono y última ubicación conocida. No necesita root por sí misma, pero la conexión depende de la versión de Android.

## Compatibilidad

El canal que cambia el modo depende del Bluetooth de cada versión de Android; ninguna app puede arreglarlo sin root.

- **Control completo:** dispositivos cuyo sistema permite abrir ese canal (por ejemplo, Android 16 QPR3 en Pixel o Android 17).
- **Control limitado:** Samsung con One UI 8.5 o anterior. La app muestra batería y posición leyendo los anuncios Bluetooth de los audífonos (Android 12 o posterior; no los emiten todo el tiempo), pero el modo solo se cambia manteniendo pulsado el tallo. Según los informes públicos, se corrige con One UI 9.

## Pestañas

- **Inicio:** los audífonos en 3D, el modo de escucha y la batería.
- **Sonido:** volumen, nivel de cada audífono, ecualizador y cuidado de la audición. El ecualizador usa los efectos de audio de Android sobre la mezcla general; no todos los dispositivos ni todas las apps lo respetan.
- **Buscar:** dónde estaba el teléfono la última vez que tuvo conectados los audífonos, un medidor de cercanía y un sonido para encontrarlos. Los AirPods no tienen GPS y la red Buscar de Apple no está abierta a otras apps, así que no se puede saber si alguien los movió después.
- **Ajustes:** dispositivos, centro de control, ventana al conectar, actualizaciones y diagnóstico.

## Instalar

1. En el dispositivo Android, abre [Releases](https://github.com/JUANJOPROGRAM/AirPodsControllerAndroid/releases) y descarga el archivo `.apk` más reciente.
2. Ábrelo y permite instalar desde esa fuente si Android lo pide.
3. Empareja los audífonos en los ajustes de Bluetooth y abre **Control AirPods**.

## Si no conecta

Pulsa **Ejecutar diagnóstico** y después **Compartir informe**. El informe oculta la dirección Bluetooth completa y el contenido de los paquetes con nombre o número de serie.

## Privacidad

El permiso de búsqueda Bluetooth sirve solo para leer la batería y la posición de los audífonos, no la ubicación.

La ubicación es opcional y solo se usa en **Buscar**. Se guarda en el dispositivo, no aparece en el diagnóstico y se puede borrar. Para guardarla con la app cerrada, Android exige «Permitir siempre». El mapa descarga imágenes de OpenStreetMap, que ve la zona consultada y la dirección IP; la dirección aproximada la resuelve el servicio de geocodificación del sistema.

Por lo demás, la app usa Internet solo para consultar y descargar versiones publicadas en GitHub. No envía datos de los audífonos ni del usuario; como en cualquier conexión, GitHub ve la dirección IP. El diagnóstico solo sale del dispositivo si tú lo compartes.

## Actualizaciones

A partir de la versión 0.2.0 la app se actualiza sola desde la sección **Actualizaciones**: busca al abrirse (como mucho cada 12 horas) o al pulsar **Buscar actualizaciones**, descarga el `.apk`, lo comprueba (tamaño, SHA-256, paquete, versión y firma) y lo instala.

- La primera vez, Android pide permiso para que la app instale actualizaciones y puede pedir que confirmes la instalación. En Android 12 o posterior, las siguientes pueden instalarse sin preguntar, según el sistema.
- Al terminar se vuelve a abrir si tiene permiso para mostrarse sobre otras apps; si no, muestra una notificación (si están permitidas).

Para publicar una versión: sube `versionCode` y `versionName`, compila con `assembleRelease` en el mismo equipo (la firma debe coincidir) y crea en GitHub una release, ni borrador ni preliminar, con etiqueta como `v0.2.0` y el `.apk` adjunto.

## Compilar

Necesita JDK 21 y el SDK de Android 36.

```
./gradlew testDebugUnitTest assembleDebug
```

## Créditos

Los datos del protocolo AAP proceden de la documentación pública de [LibrePods](https://github.com/librepods-org/librepods) y [AAP-Protocol-Definition](https://github.com/tyalie/AAP-Protocol-Defintion). Proyecto sin relación con Apple; AirPods es una marca de Apple Inc.
