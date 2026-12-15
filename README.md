# Patagonia Doctor

App para Android que revisa el teléfono, explica qué lo está frenando y abre la pantalla exacta para resolverlo. Sin anuncios, sin cuentas y sin botones de «acelerar» que no hacen nada.

| Inicio | Limpieza de archivos |
|---|---|
| <img src="docs/inicio.png" width="260" alt="Pantalla de inicio con los problemas encontrados y el estado del teléfono"> | <img src="docs/limpieza.png" width="260" alt="Limpieza de archivos con un archivo repetido elegido para borrar"> |

## Instalar

1. Descarga el APK desde la [última versión](https://github.com/Roma-69/Patagonia-Doctor/releases/latest) y ábrelo en el teléfono.
2. Acepta instalar apps de origen desconocido.

### Si el permiso de datos de uso sale gris

Android bloquea ese permiso en las apps instaladas fuera de Play Store («Controlada por la configuración restringida»). Para permitirlo:

1. Toca el interruptor gris y cierra el aviso.
2. Abre **Ajustes → Aplicaciones → Patagonia Doctor**.
3. Toca los tres puntos **⋮** y elige **Permitir configuración restringida**.
4. Vuelve a **Datos de uso de la app** y activa el interruptor.

Hazlo solo si descargaste el APK desde este repositorio. Es opcional: el WiFi, la limpieza y el estado del teléfono funcionan sin él. Los nombres pueden cambiar según la marca.

### Firma oficial

Las versiones oficiales están firmadas con este certificado SHA-256:

```
c5ead30d75705cee50a73fff008b03e19b0ccf8dc9671a63196625a7d91f0b4b
```

## Qué hace

- **Estado del teléfono:** memoria, almacenamiento, temperatura, batería y tiempo encendido.
- **WiFi:** señal en vivo, respuesta del router y de internet, velocidad de bajada y comparación de servidores DNS.
- **Historial del WiFi:** mide cada 15 minutos, muestra a qué horas falla internet y crea un informe para el operador.
- **Apps:** tamaño real, último uso y cuáles llevan más de 30 días sin abrirse.
- **Segundo plano:** qué apps mantuvieron servicios activos y cuáles arrancan sin parar.
- **Errores:** qué apps se cerraron o bloquearon en los últimos 7 días y por qué.
- **Limpieza de archivos:** repetidos, instaladores, archivos grandes y descargas antiguas. Nada se borra sin elegirlo y confirmarlo.
- **Actualizaciones:** avisa de versiones nuevas, las descarga y comprueba la firma oficial antes de instalarlas.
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
| Instalar apps | Instalar las versiones nuevas de Patagonia Doctor |
| Ver todas las apps | Listar las apps instaladas |
| `READ_LOGS` y `READ_DROPBOX_DATA` | Leer los errores de otras apps; solo se conceden por adb |

Para activar la lectura de errores:

```
adb shell "pm grant com.doctormovil.app android.permission.READ_LOGS; pm grant com.doctormovil.app android.permission.READ_DROPBOX_DATA"
```

## Privacidad

El análisis se hace en el teléfono y la app no tiene servidores propios. Solo usa internet para dos cosas: medir la conexión (contacta con Cloudflare, Google, Quad9 y el DNS de tu red) y buscar versiones nuevas en GitHub una vez al día, algo que puedes apagar. Esos servicios ven tu dirección IP, como en cualquier conexión.

## Compilar

Necesitas JDK 17 o superior y el SDK de Android 36. Con Android Studio basta con abrir la carpeta. Desde la terminal:

```
./gradlew assembleDebug testDebugUnitTest
```

El instalador queda en `app/build/outputs/apk/debug/`. Funciona en Android 10 (API 29) o superior.

## Estado

Probada en emuladores con Android 16 y 17. Todavía falta probarla en teléfonos reales y en versiones anteriores. Si encuentras un fallo, abre un *issue* con la marca, el modelo y la versión de Android.

## Licencia

El código está bajo la licencia [MIT](LICENSE). El nombre, el ícono y el paisaje son marca reservada: mira [MARCA.md](MARCA.md).
