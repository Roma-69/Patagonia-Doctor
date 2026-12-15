# Patagonia Doctor

App para Android que revisa el teléfono, explica qué lo está frenando y abre la pantalla exacta para resolverlo. Sin anuncios, sin cuentas y sin botones de «acelerar» que no hacen nada.

| Inicio | Historial del WiFi (datos de ejemplo) |
|---|---|
| <img src="docs/inicio.png" width="260" alt="Pantalla de inicio con los problemas encontrados y el estado del teléfono"> | <img src="docs/historial.png" width="260" alt="Historial del WiFi con un gráfico de problemas según la hora"> |

## Qué hace

- **Estado del teléfono:** memoria, almacenamiento, temperatura, batería y tiempo encendido.
- **WiFi:** señal en vivo, respuesta del router y de internet, velocidad de bajada y comparación de servidores DNS.
- **Historial del WiFi:** mide cada 15 minutos, muestra a qué horas falla internet y crea un informe para el operador.
- **Apps:** tamaño real, último uso y cuáles llevan más de 30 días sin abrirse.
- **Segundo plano:** qué apps mantuvieron servicios activos y cuáles arrancan sin parar.
- **Errores:** qué apps se cerraron o bloquearon en los últimos 7 días y por qué.
- **Limpieza de archivos:** repetidos, instaladores, archivos grandes y descargas antiguas. Nada se borra sin elegirlo y confirmarlo.
- **Vigilancia:** revisa cada 6 horas y avisa solo de problemas nuevos.

## Qué no puede hacer

Android no permite que una app normal repare o cierre otras apps. Patagonia Doctor encuentra el problema y abre la pantalla del sistema donde se resuelve.

## Permisos

Todos los especiales son opcionales: sin ellos, solo deja de funcionar la parte que los necesita.

| Permiso | Para qué |
|---|---|
| Acceso a datos de uso | Apps sin usar, segundo plano y tamaño real |
| Acceso a todos los archivos | Limpieza de archivos |
| Notificaciones | Avisos de la vigilancia |
| Ver todas las apps | Listar las apps instaladas |
| `READ_LOGS` y `READ_DROPBOX_DATA` | Leer los errores de otras apps; solo se conceden por adb |

Para activar la lectura de errores:

```
adb shell "pm grant com.doctormovil.app android.permission.READ_LOGS; pm grant com.doctormovil.app android.permission.READ_DROPBOX_DATA"
```

## Privacidad

El análisis se hace en el teléfono y la app no tiene servidores propios. Solo usa internet para medir la conexión: contacta con Cloudflare, Google, Quad9 y el DNS de tu red. Esos servicios ven tu dirección IP, como en cualquier conexión.

## Compilar

Necesitas JDK 17 o superior y el SDK de Android 36. Con Android Studio basta con abrir la carpeta. Desde la terminal:

```
./gradlew assembleDebug testDebugUnitTest
```

El instalador queda en `app/build/outputs/apk/debug/`. Funciona en Android 10 (API 29) o superior.

## Estado

Probada en un emulador con Android 16. Todavía falta probarla en teléfonos reales y en versiones anteriores. Si encuentras un fallo, abre un *issue* con la marca, el modelo y la versión de Android.

## Licencia

[MIT](LICENSE)
