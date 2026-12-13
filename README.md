# Willaricuy

Aplicación Android de acompañamiento y ayuda ante situaciones de violencia, desarrollada en Kotlin con interfaces XML.

## Funciones actuales

- Inicio con **Emergencia**, **Pedir ayuda** y acceso a la bandeja de alertas. La navegación principal reúne **Inicio**, **Guía** y **Perfil**.
- Emisión, recepción y cancelación de alertas comunitarias. Los receptores pueden aceptar o rechazar la solicitud y consultar la zona aproximada en el mapa al aceptar.
- Foro anónimo en **Guía**, con cuenta para publicar y mapa de avisos aprobados por distrito. El equipo revisor recibe la referencia y la foto adjunta.
- Perfil y configuración de privacidad, notificaciones e idioma, con preferencias guardadas en el teléfono.
- Opción **Ocultar**, que muestra una vista discreta con fecha y hora.

El proyecto está en desarrollo. Las alertas comunitarias usan el esquema PostgreSQL `willaricuy` del equipo a través de la API. Se puede emitir como invitado. Para recibir hace falta que el dispositivo esté vinculado a una cuenta verificada, tenga notificaciones activas y comparta su zona desde la bandeja. La cuenta del foro es independiente.

## Tecnologías

Kotlin, layouts XML, AppCompat y SharedPreferences. El mapa usa OpenStreetMap y los avisos usan Firebase Cloud Messaging cuando está configurado. Compatible con Android 5.0 (API 21) o superior.

## Ejecutar el proyecto

1. Abre la carpeta `WillaricuyAndroid` en Android Studio.
2. Selecciona **JDK 17** en la configuración de Gradle e instala **Android SDK Platform 33**.
3. Sincroniza el proyecto con Gradle.
4. Selecciona un emulador o teléfono y pulsa **Run**.

Para generar el APK de depuración desde PowerShell con JDK 17 configurado:

```powershell
.\gradlew.bat assembleDebug
```

El APK se genera en `app/build/outputs/apk/debug/app-debug.apk`.

Para usar las alertas, configura la URL de la API al compilar. El [README del backend](backend/README.md) explica cómo verificar el modelo 2.1, hacer pruebas locales, compilar para el emulador y configurar Firebase.

El foro compartido usa la misma `API_COMUNITARIA_URL`. La sección [Foro y revisión de publicaciones](backend/README.md#foro-y-revisión-de-publicaciones) explica cómo revisar los envíos y publicarlos.

## Estructura

- `app/src/main/java/com/example/willaricuy/`: pantallas y comportamiento de la aplicación.
- `app/src/main/java/com/example/willaricuy/alertas/`: conexión con la API y recepción de avisos del módulo de alertas comunitarias.
- `app/src/main/res/`: diseños, textos, colores, imágenes y fuentes.
- `backend/`: API, conexión a PostgreSQL, consultas y pruebas de alertas comunitarias.
- `gradle/`: configuración del Gradle Wrapper.
- `licencias/`: licencias de las fuentes Inter y Nunito.
