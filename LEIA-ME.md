# ServoJoy v1.0 — App Android

App de joystick para o firmware **servo_joystick_ble_v1.3** (ESP32 + 2 servos).

## Como gerar o APK pelo GitHub

1. No GitHub, crie um repositório novo (ex.: `servojoy-app`). Pode ser privado.
2. Na página do repositório, clique em **uploading an existing file**.
3. Arraste **todo o conteúdo** desta pasta (não a pasta em si) e clique em **Commit changes**.
4. Abra a aba **Actions** e espere o "Compilar APK" ficar verde (cerca de 5 minutos).
5. O APK aparece em **Releases** (lado direito da página inicial do repositório)
   com o nome `ServoJoy_v1.0.apk`.

Se a pasta `.github` não subir junto (ela começa com ponto), crie o arquivo manualmente:
**Add file → Create new file**, nome `.github/workflows/compilar-apk.yml`, e cole o conteúdo.

## Instalar no celular

- Baixe o `ServoJoy_v1.0.apk` pelo celular (página Releases) e toque nele.
- Permita "instalar apps desconhecidos" quando o Android pedir.
- Requer Android 8.0 ou mais novo.

## Mudar a versão

Em uma versão nova, altere `versionCode`/`versionName` em `app/build.gradle.kts`
e `VERSAO` em `.github/workflows/compilar-apk.yml`.
A chave de assinatura (`app/servojoy.keystore`) é fixa, então dá para instalar por cima.
