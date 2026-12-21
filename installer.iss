#define MyAppName "Just Drop it"
#define MyAppVersion "2.0.0"
#define MyAppPublisher "Just Drop it"
#define MyAppExeName "Just Drop it.exe"
#ifndef BinaryDir
  #define BinaryDir "dist"
#endif

[Setup]
AppId={{9F4C2A1E-7B34-4D89-B2E1-5C8F90A14E22}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppPublisher={#MyAppPublisher}
DefaultDirName={autopf}\{#MyAppName}
DefaultGroupName={#MyAppName}
AllowNoIcons=yes
OutputDir=Output
OutputBaseFilename=Just_Drop_it_Setup
Compression=lzma2/ultra64
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
PrivilegesRequired=admin
UninstallDisplayIcon={app}\{#MyAppExeName}
SetupIconFile=icon.ico

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "Create a &Desktop shortcut"; GroupDescription: "Additional shortcuts:"
Name: "firewall"; Description: "Allow Just Drop it through Windows Firewall (for Wi-Fi & Hotspot sharing)"; GroupDescription: "Network:"

[Files]
Source: "{#BinaryDir}\{#MyAppExeName}"; DestDir: "{app}"; Flags: ignoreversion

[InstallDelete]
Type: files; Name: "{autodesktop}\PC Drop.lnk"
Type: files; Name: "{autoprograms}\PC Drop\PC Drop.lnk"
Type: files; Name: "{autoprograms}\PC Drop\Uninstall PC Drop.lnk"

[Icons]
Name: "{autoprograms}\{#MyAppName}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"
Name: "{autoprograms}\{#MyAppName}\Uninstall {#MyAppName}"; Filename: "{uninstallexe}"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; Tasks: desktopicon

[Run]
Filename: "netsh"; Parameters: "advfirewall firewall add rule name=""Just Drop it HTTP"" dir=in action=allow protocol=TCP localport=8000-8019 program=""{app}\{#MyAppExeName}"" remoteip=localsubnet"; Flags: runhidden; Tasks: firewall
Filename: "netsh"; Parameters: "advfirewall firewall add rule name=""Just Drop it Discovery"" dir=in action=allow protocol=UDP localport=53318 program=""{app}\{#MyAppExeName}"" remoteip=localsubnet"; Flags: runhidden; Tasks: firewall
Filename: "{app}\{#MyAppExeName}"; Description: "Launch {#MyAppName}"; Flags: nowait postinstall skipifsilent

[UninstallRun]
Filename: "netsh"; Parameters: "advfirewall firewall delete rule name=""Just Drop it HTTP"""; Flags: runhidden; RunOnceId: "RemoveFirewallHTTP"
Filename: "netsh"; Parameters: "advfirewall firewall delete rule name=""Just Drop it Discovery"""; Flags: runhidden; RunOnceId: "RemoveFirewallUDP"
