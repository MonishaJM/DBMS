Write-Host "=== Starting BookNest Web Server ===" -ForegroundColor Cyan

Set-Location -Path $PSScriptRoot

# 1. Stop any old Java process holding port 8080
Get-Process java -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue

# 2. Clean up any broken/empty (< 500 KB) JAR files inside lib\
New-Item -ItemType Directory -Force -Path "lib" | Out-Null
Get-ChildItem -Path "lib" -Filter "mysql-connector*.jar" -ErrorAction SilentlyContinue | Where-Object { $_.Length -lt 500000 } | ForEach-Object {
    Write-Host "Removing corrupted/empty JAR: $($_.Name) ($($_.Length) bytes)" -ForegroundColor Yellow
    Remove-Item $_.FullName -Force -ErrorAction SilentlyContinue
}

# 3. Look for a valid (> 500 KB) mysql-connector*.jar in lib\ or anywhere in user profile
$jar = Get-ChildItem -Path "lib" -Filter "mysql-connector*.jar" -ErrorAction SilentlyContinue | Where-Object { $_.Length -ge 500000 } | Select-Object -First 1
if (-not $jar) {
    $validJar = Get-ChildItem -Path $env:USERPROFILE -Recurse -Filter "mysql-connector*.jar" -ErrorAction SilentlyContinue | Where-Object { $_.Length -ge 500000 } | Select-Object -First 1
    if ($validJar) {
        Copy-Item $validJar.FullName -Destination "lib\" -Force
        Write-Host "Copied valid $($validJar.Name) into lib\ automatically!" -ForegroundColor Green
    } else {
        Write-Host "Downloading valid MySQL JDBC Driver (mysql-connector-j-9.1.0.jar) into lib\ ..." -ForegroundColor Yellow
        try {
            [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
            $url = "https://repo1.maven.org/maven2/com/mysql/mysql-connector-j/9.1.0/mysql-connector-j-9.1.0.jar"
            $dest = Join-Path (Resolve-Path "lib") "mysql-connector-j-9.1.0.jar"
            Invoke-WebRequest -Uri $url -OutFile $dest -UseBasicParsing
            if ((Test-Path $dest) -and ((Get-Item $dest).Length -ge 500000)) {
                Write-Host "Downloaded mysql-connector-j-9.1.0.jar successfully!" -ForegroundColor Green
            } else {
                Remove-Item $dest -Force -ErrorAction SilentlyContinue
                Write-Host "[ERROR] Download failed or incomplete. Please check your internet connection." -ForegroundColor Red
                exit 1
            }
        } catch {
            Write-Host "[ERROR] Could not download MySQL JDBC driver: $_" -ForegroundColor Red
            exit 1
        }
    }
}

# 4. Compile all Java source files
New-Item -ItemType Directory -Force -Path "bin" | Out-Null
$sources = (Get-ChildItem -Path "src" -Recurse -Filter "*.java").FullName
$cp = "bin;lib\*"
javac -cp "lib\*" -d bin $sources
if ($LASTEXITCODE -ne 0) {
    Write-Host "Compilation failed!" -ForegroundColor Red
    exit 1
}

# 5. Run BookNestServer
Write-Host "Launching BookNestServer on http://localhost:8080 ..." -ForegroundColor Green
java -cp $cp com.booknest.web.BookNestServer
