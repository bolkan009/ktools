# Crea la firma de tus apps EN TU COMPUTADORA. No envía nada a ningún lado.
# Solo se hace una vez. Si pierdes la firma, no podrás actualizar tus apps publicadas.
param([switch]$Prueba, [string]$Carpeta = (Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'Alkoba-firma'))
$ErrorActionPreference = 'Stop'
$archivo = Join-Path $Carpeta 'alkoba.p12'
# Una firma creada cuando las apps se llamaban Ktools sigue sirviendo, y no conviene tener dos.
$anterior = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'Ktools-firma\ktools.p12'
foreach ($f in $archivo, $anterior) {
    if (Test-Path $f) {
        Write-Host "Ya tienes una firma en $f. No hago nada para no reemplazarla." -ForegroundColor Yellow
        return
    }
}
New-Item -ItemType Directory -Force $Carpeta | Out-Null

$azar = [Security.Cryptography.RandomNumberGenerator]::Create()
$bytes = New-Object byte[] 24
$azar.GetBytes($bytes)
$clave = -join ($bytes | ForEach-Object { '{0:x2}' -f $_ })

$rsa = New-Object Security.Cryptography.RSACng -ArgumentList 4096
$peticion = New-Object Security.Cryptography.X509Certificates.CertificateRequest('CN=Alkoba', $rsa,
    [Security.Cryptography.HashAlgorithmName]::SHA256, [Security.Cryptography.RSASignaturePadding]::Pkcs1)
$ahora = [DateTimeOffset]::UtcNow
$cert = $peticion.CreateSelfSigned($ahora.AddDays(-1), $ahora.AddYears(40))
$pfx = $cert.Export([Security.Cryptography.X509Certificates.X509ContentType]::Pfx, $clave)
[IO.File]::WriteAllBytes($archivo, $pfx)
[IO.File]::WriteAllText((Join-Path $Carpeta 'clave.txt'), $clave)
$huella = $cert.GetCertHashString()
Write-Host "`nFirma creada en $Carpeta" -ForegroundColor Green
Write-Host "Huella publica (se puede compartir): $huella"
if ($Prueba) { return }

$pagina = 'https://github.com/bolkan009/ktools/settings/secrets/actions/new'
[Convert]::ToBase64String($pfx) | Set-Clipboard
Start-Process $pagina
Write-Host "`n1 de 2. En la pagina que se abrio:"
Write-Host "   Name:   FIRMA_BASE64"
Write-Host "   Secret: pega con Ctrl+V  y pulsa Add secret"
Read-Host "Cuando termines, pulsa Enter aqui" | Out-Null
$clave | Set-Clipboard
Start-Process $pagina
Write-Host "`n2 de 2. En la pagina nueva:"
Write-Host "   Name:   FIRMA_CLAVE"
Write-Host "   Secret: pega con Ctrl+V  y pulsa Add secret"
Read-Host "Cuando termines, pulsa Enter aqui" | Out-Null
Set-Clipboard ' '
Write-Host "`nListo. Copia la carpeta $Carpeta a una USB y guardala bien." -ForegroundColor Green
Write-Host "No la compartas ni la subas a internet: quien la tenga puede publicar apps en tu nombre." -ForegroundColor Yellow
