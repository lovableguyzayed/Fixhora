# Makes the release signing key for FixoraX on Windows, and helps put it on GitHub.
# On a Mac or Linux use make-release-keystore.sh. The whole story is in 08_RELEASE_KEY.md.
#
# WHY THIS MATTERS
#   Android installs an update only if it is signed with the SAME key as the app on the phone.
#   Lose the key and no installed app can ever be updated again.
#
# Run this on your own computer. The key and its password must never be pasted into a chat, a
# ticket or a commit.
#
# Kept to what Windows PowerShell 5.1 understands, and to plain ASCII: 5.1 reads a file without a
# byte order mark in the old Windows encoding.

param(
  [string]$Folder = (Join-Path $HOME 'FixoraX-key'),
  [string]$SecretsPage = 'https://github.com/lovableguyzayed/Fixhora/settings/secrets/actions/new'
)
$ErrorActionPreference = 'Stop'

$KeyFile = Join-Path $Folder 'fixhora-release.jks'
$KeyAlias = 'fixhora'
$ValidityDays = 10950 # 30 years; a signing key has to outlive the app.

function Stop-With([string]$Message) {
  Write-Host ''
  Write-Host "RUKA: $Message" -ForegroundColor Red
  exit 1
}

function Find-Keytool {
  $found = Get-Command keytool -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($found) { return $found.Source }
  $places = @()
  if ($env:JAVA_HOME) { $places += Join-Path $env:JAVA_HOME 'bin\keytool.exe' }
  if ($env:ProgramFiles) {
    foreach ($place in 'Android\Android Studio\jbr', 'Android\Android Studio\jre', 'Eclipse Adoptium\*', 'Java\*', 'Microsoft\jdk-*') {
      $places += Join-Path $env:ProgramFiles "$place\bin\keytool.exe"
    }
  }
  foreach ($place in $places) {
    $file = Get-Item $place -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($file) { return $file.FullName }
  }
  return $null
}

function Read-Password([string]$Prompt) {
  $typed = Read-Host -Prompt $Prompt -AsSecureString
  return (New-Object System.Net.NetworkCredential('', $typed)).Password
}

function Get-Fingerprint {
  # Only what it says on stdout: in Windows PowerShell, redirecting stderr turns every line of it
  # into an error that stops the script.
  $lines = & $keytool '-J-Duser.language=en' -list -v -keystore $KeyFile -alias $KeyAlias '-storepass:env' FIXORAX_KEY_PASSWORD
  if ($LASTEXITCODE -ne 0) { return $null }
  foreach ($line in $lines) {
    if ($line -match '^\s*SHA256:\s*([0-9A-F:]+)\s*$') { return $Matches[1] }
  }
  return $null
}

$keytool = Find-Keytool
if (-not $keytool) {
  Stop-With ("Java nahi mila. Ye line chalayein, phir PowerShell band karke dobara kholein:`n" +
    '  winget install EclipseAdoptium.Temurin.21.JDK')
}

try {
  if (Test-Path $KeyFile) {
    # Never made again: a second key cannot update what the first one signed.
    Write-Host "Aapki key pehle se bani hui hai: $KeyFile"
    Write-Host 'Nayi key NAHI banegi. Sirf GitHub wala hissa dobara karte hain.'
    $env:FIXORAX_KEY_PASSWORD = Read-Password 'Key ka password'
    if (-not $env:FIXORAX_KEY_PASSWORD) { Stop-With 'Password khaali hai.' }
  } else {
    Write-Host 'KADAM 1: password'
    Write-Host 'Ek naya password sochein aur PEHLE KAAGAZ PAR LIKHEIN. Kho gaya to koi wapas nahi la sakta.'
    Write-Host 'Kam se kam 12 akshar, sirf A-Z a-z 0-9, jisme akshar aur ank dono hon.'
    Write-Host 'Type karte waqt kuch saaf nahi dikhega, ye theek hai.'
    while ($true) {
      $first = Read-Password 'Password'
      if ($first -cnotmatch '^(?=.*[A-Za-z])(?=.*[0-9])[A-Za-z0-9]{12,}$') {
        Write-Host 'Ye nahi chalega: 12 ya zyada akshar, sirf A-Z a-z 0-9, akshar aur ank dono.' -ForegroundColor Yellow
      } elseif ($first -cne (Read-Password 'Wahi password dobara')) {
        Write-Host 'Dono alag hain. Phir se.' -ForegroundColor Yellow
      } else { break }
    }
    $env:FIXORAX_KEY_PASSWORD = $first
    New-Item -ItemType Directory -Force -Path $Folder | Out-Null
    # The password goes through the environment: arguments are visible to other programs.
    & $keytool -genkeypair -storetype PKCS12 -keystore $KeyFile -alias $KeyAlias `
      -keyalg RSA -keysize 4096 -validity $ValidityDays `
      '-storepass:env' FIXORAX_KEY_PASSWORD -dname 'CN=FixoraX, O=FixoraX, C=IN'
    if ($LASTEXITCODE -ne 0) { Stop-With 'Key nahi bani. Upar likha error mujhe bhejein (password NAHI).' }
  }

  $fingerprint = Get-Fingerprint
  if (-not $fingerprint) { Stop-With 'Is password se key nahi khuli. Script dobara chalakar sahi password daalein.' }

  Write-Host ''
  Write-Host 'Key taiyaar hai aur password se khulti hai.' -ForegroundColor Green
  Write-Host "  File: $KeyFile"
  Write-Host "  Pehchaan (raaz nahi hai): $fingerprint"
  Write-Host ''
  Write-Host 'KADAM 2: is file ki ek copy pen drive par bhi rakhein. File aur password kisi ko na bhejein.'
  Read-Host 'Copy rakh li? Enter dabayein' | Out-Null

  Write-Host ''
  Write-Host 'KADAM 3: GitHub par password'
  Write-Host '  Browser me GitHub ka page khulega (sign in maange to kar lein). Na khule to ye pata kholein:'
  Write-Host "  $SecretsPage"
  Write-Host '  Name me likhein:    RELEASE_KEYSTORE_PASSWORD'
  Write-Host '  Secret me likhein:  aapka password, kaagaz se dekhkar'
  Write-Host '  Phir Add secret dabayein.'
  try { Start-Process $SecretsPage } catch { Write-Host '  (Browser apne aap nahi khula.)' }
  Read-Host 'Ho gaya? Enter dabayein' | Out-Null

  $text = [Convert]::ToBase64String([IO.File]::ReadAllBytes($KeyFile))
  Write-Host ''
  Write-Host 'KADAM 4: GitHub par key'
  try {
    Set-Clipboard -Value $text
    # It can fail without a word, for example while another program holds the clipboard.
    if ("$(Get-Clipboard -Raw)".Trim() -cne $text) { throw 'Not copied' }
    Write-Host '  Key ka lamba text copy ho chuka hai. Usi page par ek aur secret banayein (New repository secret):'
    Write-Host '  Name me likhein:    RELEASE_KEYSTORE_BASE64'
    Write-Host '  Secret me:          Ctrl+V dabayein'
    Write-Host '  Phir Add secret dabayein.'
    Read-Host 'Ho gaya? Enter dabayein' | Out-Null
    Set-Clipboard -Value ' '
  } catch {
    $textFile = Join-Path $Folder 'github-ke-liye.txt'
    [IO.File]::WriteAllText($textFile, $text)
    Write-Host "  Copy nahi ho paya. Ye file kholkar poora text khud copy karein: $textFile"
    Write-Host '  Name me likhein:    RELEASE_KEYSTORE_BASE64'
    Read-Host 'Ho gaya? Enter dabayein' | Out-Null
    Remove-Item $textFile
  }

  Write-Host ''
  Write-Host 'Ho gaya. Ab Claude ko likhein: key ho gayi' -ForegroundColor Green
} finally {
  Remove-Item Env:FIXORAX_KEY_PASSWORD -ErrorAction SilentlyContinue
}
