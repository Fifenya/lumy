; Установщик Lumy Desk. Windows 8.1 и новее, нужен .NET Framework 4.8 (на Windows 10/11 уже есть).
#define AppName "Lumy Desk"
#define AppVersion "0.5.0"

[Setup]
AppId={{B7C1F3A2-5D1E-4C2A-9E58-4D2F6A0C7A11}
AppName={#AppName}
AppVersion={#AppVersion}
AppPublisher=Lumy
DefaultDirName={autopf}\Lumy Desk
DefaultGroupName=Lumy
UninstallDisplayIcon={app}\Lumy.exe
OutputDir=..\dist
OutputBaseFilename=Lumy-Desk-Setup
Compression=lzma2
SolidCompression=yes
MinVersion=6.3.9600
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
WizardStyle=modern
DisableProgramGroupPage=yes

[Languages]
Name: "russian"; MessagesFile: "compiler:Languages\Russian.isl"

[Tasks]
Name: "desktopicon"; Description: "Значок на рабочем столе"; Flags: unchecked

[Files]
Source: "LumyWin\bin\Release\net48\Lumy.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "LumyWin\bin\Release\net48\Lumy.exe.config"; DestDir: "{app}"; Flags: ignoreversion skipifsourcedoesntexist

[Icons]
Name: "{group}\Lumy Desk"; Filename: "{app}\Lumy.exe"
Name: "{autodesktop}\Lumy Desk"; Filename: "{app}\Lumy.exe"; Tasks: desktopicon

; ссылки lumy://join?… открываются в Lumy Desk
[Registry]
Root: HKA; Subkey: "Software\Classes\lumy"; ValueType: string; ValueData: "URL:Lumy"; Flags: uninsdeletekey
Root: HKA; Subkey: "Software\Classes\lumy"; ValueType: string; ValueName: "URL Protocol"; ValueData: ""
Root: HKA; Subkey: "Software\Classes\lumy\shell\open\command"; ValueType: string; ValueData: """{app}\Lumy.exe"" ""%1"""

[Run]
Filename: "{app}\Lumy.exe"; Description: "Запустить Lumy Desk"; Flags: nowait postinstall skipifsilent

[Code]
function InitializeSetup(): Boolean;
var
  Release: Cardinal;
begin
  Result := True;
  // 528040 = .NET Framework 4.8
  if (not RegQueryDWordValue(HKLM, 'SOFTWARE\Microsoft\NET Framework Setup\NDP\v4\Full', 'Release', Release))
     or (Release < 528040) then
  begin
    if MsgBox('Для Lumy Desk нужен Microsoft .NET Framework 4.8. Его можно скачать на сайте Microsoft ' +
              '(на Windows 8.1 ставится отдельно). Продолжить установку?', mbConfirmation, MB_YESNO) = IDNO then
      Result := False;
  end;
end;
