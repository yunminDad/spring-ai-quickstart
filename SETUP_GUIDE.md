# Spring Boot + Spring AI (Gemini) 환경 설정 및 설치 가이드

Windows(PowerShell) 환경에서 **Java 21 + Spring Boot + Spring AI(Google GenAI / Gemini) + Eclipse(Spring Tools 5)** 개발 환경을 처음부터 구성하는 순서입니다.

---

## 1단계. Java 21 (JDK) 설치

```powershell
# Eclipse Temurin JDK 21 (LTS) 설치
winget install --id EclipseAdoptium.Temurin.21.JDK -e --accept-source-agreements --accept-package-agreements

# 새 PowerShell 창을 연 뒤 설치 확인
java -version
```

- 기본 설치 경로: `C:\Program Files\Eclipse Adoptium\jdk-21...`

---

## 2단계. Eclipse IDE (Spring Tools for Eclipse 5) 설치

```powershell
# (선택) 설치 가능한 패키지 확인
winget search "Spring Tool"

# Spring Tools for Eclipse 설치
winget install --id VMware.SpringToolSuite -e --accept-source-agreements --accept-package-agreements
```

---

## 3단계. 바탕화면 바로가기 아이콘 생성

```powershell
$desktop = [Environment]::GetFolderPath('Desktop')
$exe = Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet\Packages\VMware.SpringToolSuite*" -Recurse -Filter "SpringToolsForEclipse.exe" | Select-Object -First 1

$ws = New-Object -ComObject WScript.Shell
$sc = $ws.CreateShortcut((Join-Path $desktop "Spring Tools for Eclipse.lnk"))
$sc.TargetPath = $exe.FullName
$sc.WorkingDirectory = $exe.DirectoryName
$sc.IconLocation = "$($exe.FullName),0"
$sc.Description = "Spring Tools for Eclipse 5 (Java / Spring Boot / Spring AI IDE)"
$sc.Save()
```

---

## 4단계. Spring Initializr (`start.spring.io`)로 빈 프로젝트 생성

브라우저에서 [https://start.spring.io](https://start.spring.io/)에 접속해 **Gradle - Groovy / Java 21 / Spring Boot 4.2.1 / Dependencies: `Spring Web`, `Google GenAI`**를 선택해 다운로드하는 것과 동일한 PowerShell 명령어입니다.

```powershell
New-Item -ItemType Directory -Force -Path 'C:\Temp' | Out-Null

$url = 'https://start.spring.io/starter.zip?type=gradle-project&language=java&bootVersion=4.2.1&baseDir=spring-ai-quickstart&groupId=com.example&artifactId=spring-ai-quickstart&name=spring-ai-quickstart&description=Spring+AI+Official+Quickstart&packageName=com.example.spring_ai_quickstart&packaging=jar&javaVersion=21&dependencies=web,spring-ai-google-genai'

Invoke-WebRequest -Uri $url -OutFile 'C:\Temp\spring-ai-quickstart.zip'
Expand-Archive -Path 'C:\Temp\spring-ai-quickstart.zip' -DestinationPath 'C:\WORK' -Force
Remove-Item 'C:\Temp\spring-ai-quickstart.zip' -Force
```

- 생성 위치: `C:\WORK\spring-ai-quickstart`

---

## 5단계. 프로젝트 기본 파일 설정

### 1) `src/main/resources/application.properties`
```properties
spring.application.name=spring-ai-quickstart
spring.ai.google.genai.api-key=${GEMINI_API_KEY:}
spring.ai.google.genai.chat.options.model=gemini-3.5-flash-lite
```

### 2) `src/main/java/com/example/spring_ai_quickstart/ChatController.java`
- `ChatClient.Builder`를 주입받아 `ChatClient`를 생성하고 `/ai` 엔드포인트로 Gemini 호출

### 3) `src/test/java/com/example/spring_ai_quickstart/SpringAiQuickstartApplicationTests.java`
- API 키 환경변수 없이도 `gradlew build` 테스트가 통과하도록 더미 키 지정:
```java
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-dummy-key")
```

---

## 6단계. Gradle 빌드 및 실행

### 방법 A: 터미널(PowerShell)에서 실행
```powershell
cd C:\WORK\spring-ai-quickstart

# 빌드 및 테스트 검증
.\gradlew.bat build

# Gemini API 키 설정 후 서버 실행
$env:GEMINI_API_KEY = "Google_AI_Studio에서_발급받은_키"
.\gradlew.bat bootRun
```

### 방법 B: Eclipse에서 Import 후 실행
1. 바탕화면 **`Spring Tools for Eclipse`** 실행
2. `File` → `Import...` → `Gradle` → **`Existing Gradle Project`** → `C:\WORK\spring-ai-quickstart` 선택 → `Finish`
3. `SpringAiQuickstartApplication.java` 우클릭 → `Run As` → `Run Configurations...` → `Environment` 탭에 `GEMINI_API_KEY` 추가
4. `Run As` → **`Spring Boot App`** 실행
5. 브라우저에서 `http://localhost:8080/ai` 접속하여 응답 확인

---

## 참고: Gemini 무료 API 키 발급
- [Google AI Studio API Keys](https://aistudio.google.com/apikey)에서 무료 API 키 생성 후 `GEMINI_API_KEY` 환경변수에 등록합니다.
- API 키는 코드나 Git 저장소에 직접 커밋하지 않도록 주의하세요.
