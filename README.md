# Control AirPods para Android y Windows

Controla unos AirPods Pro, incluidas copias que usan el mismo canal, desde el móvil o desde el PC.

## ¿Cuál descargo?

| | 📱 Móvil (Android) | 💻 PC (Windows) |
|---|---|---|
| **Descarga** | [Última versión para móvil](https://github.com/JUANJOPROGRAM/AirPodsControllerAndroid/releases/latest) | [Control AirPods para PC 1.0.0](https://github.com/JUANJOPROGRAM/AirPodsControllerAndroid/releases/tag/pc-v1.0.0) |
| **Archivo** | termina en `.apk` | `ControlAirPods-PC-….exe` |
| **Etiqueta de la versión** | `v2.1.2`, `v2.1.1`… | `pc-v1.0.0`… |
| **Funciona en** | Android 9 o posterior | Windows 10 (2004) u 11, de 64 bits |
| **Código** | [`app/`](app) | [`windows/`](windows) |

| Función | Móvil | PC |
|---|---|---|
| Audífonos y estuche en 3D | Sí | Sí |
| Batería de cada audífono y del estuche | Sí | Sí |
| Conectar y desconectar | Según el sistema | Sí |
| Volumen y nivel de cada audífono | Sí | Sí |
| Límite y aviso de volumen alto | Sí | Sí |
| Volumen al conectar | Sí | Sí |
| Ventana al conectar | Sí | Sí, junto al reloj |
| Buscar: última ubicación | GPS del móvil | Aproximada, por Wi-Fi |
| Buscar: cercanía y hacerlos sonar | Sí | Sí |
| Cristal (Liquid Glass) con opacidad de 0 a 100 | Sí | Sí |
| Modo de ruido (Cancelación, Ambiente…) | Según el sistema | No |
| Ecualizador | Sí | No |

# 📱 Móvil (Android)

Modo de escucha (Desactivado, Ambiente, Adaptativo y Cancelación), batería, ecualizador, volumen de cada audífono y última ubicación conocida. No necesita root por sí misma, pero la conexión depende de la versión de Android.

### Compatibilidad

El canal que cambia el modo depende del Bluetooth de cada versión de Android; ninguna app puede arreglarlo sin root.

- **Control completo:** dispositivos cuyo sistema permite abrir ese canal (por ejemplo, Android 16 QPR3 en Pixel o Android 17).
- **Control limitado:** Samsung con One UI 8.5 o anterior. La app muestra batería y posición leyendo los anuncios Bluetooth de los audífonos (Android 12 o posterior; no los emiten todo el tiempo), pero el modo solo se cambia manteniendo pulsado el tallo. Según los informes públicos, se corrige con One UI 9.

### Pestañas

- **Inicio:** los audífonos en 3D, el modo de escucha y la batería.
- **Sonido:** volumen, nivel de cada audífono, ecualizador y cuidado de la audición. El ecualizador usa los efectos de audio de Android sobre la mezcla general; no todos los dispositivos ni todas las apps lo respetan.
- **Buscar:** dónde estaba el teléfono la última vez que tuvo conectados los audífonos, un medidor de cercanía y un sonido para encontrarlos. Los AirPods no tienen GPS y la red Buscar de Apple no está abierta a otras apps, así que no se puede saber si alguien los movió después.
- **Ajustes:** dispositivos, centro de control, ventana al conectar, actualizaciones y diagnóstico.

### Instalar

1. En el dispositivo Android, abre [la última versión para móvil](https://github.com/JUANJOPROGRAM/AirPodsControllerAndroid/releases/latest) y descarga el archivo `.apk`.
2. Ábrelo y permite instalar desde esa fuente si Android lo pide.
3. Empareja los audífonos en los ajustes de Bluetooth y abre **Control AirPods**.

### Si no conecta

Pulsa **Ejecutar diagnóstico** y después **Compartir informe**. El informe oculta la dirección Bluetooth completa y el contenido de los paquetes con nombre o número de serie.

### Privacidad

El permiso de búsqueda Bluetooth sirve solo para leer la batería y la posición de los audífonos, no la ubicación.

La ubicación es opcional y solo se usa en **Buscar**. Se guarda en el dispositivo, no aparece en el diagnóstico y se puede borrar. Para guardarla con la app cerrada, Android exige «Permitir siempre». El mapa descarga imágenes de OpenStreetMap, que ve la zona consultada y la dirección IP; la dirección aproximada la resuelve el servicio de geocodificación del sistema.

Por lo demás, la app usa Internet solo para consultar y descargar versiones publicadas en GitHub. No envía datos de los audífonos ni del usuario; como en cualquier conexión, GitHub ve la dirección IP. El diagnóstico solo sale del dispositivo si tú lo compartes.

### Actualizaciones

A partir de la versión 0.2.0 la app se actualiza sola desde la sección **Actualizaciones**: busca al abrirse (como mucho cada 12 horas) o al pulsar **Buscar actualizaciones**, descarga el `.apk`, lo comprueba (tamaño, SHA-256, paquete, versión y firma) y lo instala.

- La primera vez, Android pide permiso para que la app instale actualizaciones y puede pedir que confirmes la instalación. En Android 12 o posterior, las siguientes pueden instalarse sin preguntar, según el sistema.
- Al terminar se vuelve a abrir si tiene permiso para mostrarse sobre otras apps; si no, muestra una notificación (si están permitidas).

Para publicar una versión: sube `versionCode` y `versionName`, compila con `assembleRelease` en el mismo equipo (la firma debe coincidir) y crea en GitHub una release, ni borrador ni preliminar, con etiqueta como `v0.2.0` y el `.apk` adjunto.

### Compilar

Necesita JDK 21 y el SDK de Android 36.

```
./gradlew testDebugUnitTest assembleDebug
```

# 💻 PC (Windows)

App de escritorio hecha con WinUI 3, con las mismas pestañas que la de Android y la barra de cristal.

![Inicio, Sonido, Buscar y Ajustes en Windows, con datos de ejemplo](docs/pc.png)

### Instalar

1. Abre [Control AirPods para PC](https://github.com/JUANJOPROGRAM/AirPodsControllerAndroid/releases/tag/pc-v1.0.0) y descarga `ControlAirPods-PC-1.0.0.exe`.
2. Guárdalo en una carpeta tuya, por ejemplo Documentos, y ábrelo. No necesita instalación ni nada más.
3. El archivo no lleva firma de pago, así que Windows puede avisar de que no lo conoce. Si lo has bajado de esta página, pulsa **Más información** y **Ejecutar de todas formas**.
4. Empareja los audífonos en la configuración de Bluetooth de Windows.

Al cerrar la ventana, la app sigue junto al reloj. Se puede cambiar en **Ajustes**.

### Qué no puede hacer

- **Cambiar el modo de ruido.** Los AirPods lo hacen por un canal Bluetooth (L2CAP) que Windows reserva a los controladores del sistema; una app normal no puede abrirlo. Se cambia manteniendo pulsado el tallo.
- **Ecualizar el sonido.** En Windows también hace falta un controlador de audio.
- **Ubicación exacta.** Un PC no suele tener GPS: Windows calcula la posición con las redes Wi-Fi.

### Privacidad

La batería se lee de los anuncios Bluetooth de los propios audífonos. La ubicación es opcional, se guarda solo en el PC y se puede borrar. La app usa Internet para las imágenes del mapa (OpenStreetMap) y para buscar versiones en GitHub; ambos ven la dirección IP. Los ajustes están en `%LOCALAPPDATA%\ControlAirPods`.

### Actualizaciones

Se actualiza desde **Ajustes**: descarga el nuevo `.exe`, comprueba su tamaño y su SHA-256 y sustituye al anterior. Solo mira las versiones con etiqueta `pc-v`.

Para publicar una versión: cambia `Version` en `windows/Directory.Build.props`, genera el archivo y crea la release con etiqueta `pc-vX.Y.Z` y `--latest=false`. Lo último es importante: la app de Android busca su actualización en la versión marcada como «Latest», que siempre debe ser la del móvil.

### Compilar

Necesita el SDK de .NET 10.

```
cd windows
dotnet test tests/Core.Tests
dotnet test tests/Scene.Tests
dotnet publish src/App -c Release -p:Platform=x64
```

# Créditos

Los datos del protocolo AAP proceden de la documentación pública de [LibrePods](https://github.com/librepods-org/librepods) y [AAP-Protocol-Definition](https://github.com/tyalie/AAP-Protocol-Defintion). Proyecto sin relación con Apple; AirPods es una marca de Apple Inc.
