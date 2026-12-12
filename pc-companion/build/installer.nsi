; c7c9d5 Companion Sync Hub — NSIS Installer Script
; Produces: c7c9d5-Hub-Setup.exe

!include "MUI2.nsh"

!define APP_NAME "c7c9d5 Companion Sync Hub"
!define APP_EXE "c7c9d5-Hub.exe"
!define APP_VERSION "1.0.0"
!define PUBLISHER "c7c9d5 Project"

!ifndef PORTABLE_EXE
  !define PORTABLE_EXE "..\dist\c7c9d5-Hub-Portable.exe"
!endif
!ifndef OUT_DIR
  !define OUT_DIR "..\dist"
!endif
!ifndef APP_ICON
  !define APP_ICON "windows\icon.ico"
!endif

Name "${APP_NAME} ${APP_VERSION}"
OutFile "${OUT_DIR}\c7c9d5-Hub-Setup.exe"
InstallDir "$LOCALAPPDATA\Programs\c7c9d5"
InstallDirRegKey HKCU "Software\c7c9d5" "InstallDir"
RequestExecutionLevel user

!define MUI_ICON "${APP_ICON}"
!define MUI_UNICON "${APP_ICON}"
!define MUI_ABORTWARNING
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!define MUI_FINISHPAGE_RUN "$INSTDIR\${APP_EXE}"
!insertmacro MUI_PAGE_FINISH

!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES

!insertmacro MUI_LANGUAGE "English"

Section "Install c7c9d5 Companion Sync Hub" SecCore
  SetOutPath "$INSTDIR"
  File "/oname=${APP_EXE}" "${PORTABLE_EXE}"

  WriteRegStr HKCU "Software\c7c9d5" "InstallDir" "$INSTDIR"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\c7c9d5" "DisplayName" "${APP_NAME}"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\c7c9d5" "DisplayVersion" "${APP_VERSION}"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\c7c9d5" "Publisher" "${PUBLISHER}"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\c7c9d5" "DisplayIcon" '"$INSTDIR\${APP_EXE}",0'
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\c7c9d5" "UninstallString" '"$INSTDIR\Uninstall.exe"'

  CreateDirectory "$SMPROGRAMS\c7c9d5"
  CreateShortcut "$SMPROGRAMS\c7c9d5\${APP_NAME}.lnk" "$INSTDIR\${APP_EXE}"
  CreateShortcut "$SMPROGRAMS\c7c9d5\Uninstall c7c9d5.lnk" "$INSTDIR\Uninstall.exe"
  CreateShortcut "$DESKTOP\${APP_NAME}.lnk" "$INSTDIR\${APP_EXE}"

  WriteUninstaller "$INSTDIR\Uninstall.exe"
SectionEnd

Section "Uninstall"
  ; Strictly non-destructive: removes only application binaries/shortcuts, never user archives or drops.
  Delete "$INSTDIR\${APP_EXE}"
  Delete "$INSTDIR\Uninstall.exe"
  RMDir "$INSTDIR"

  Delete "$SMPROGRAMS\c7c9d5\${APP_NAME}.lnk"
  Delete "$SMPROGRAMS\c7c9d5\Uninstall c7c9d5.lnk"
  RMDir "$SMPROGRAMS\c7c9d5"
  Delete "$DESKTOP\${APP_NAME}.lnk"

  DeleteRegKey HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\c7c9d5"
  DeleteRegKey HKCU "Software\c7c9d5"
SectionEnd
