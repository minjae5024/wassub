// jenkins-plugins.groovy
//
// 연동(connect) 1단계: 우리 스크립트가 전제하는 플러그인을 보장한다.
// Jenkins Script Console(POST /scriptText)에서 실행된다.
//
// ── ⚠️ 플러그인 클래스를 import 하지 마라 ────────────────────────────────────
// Groovy는 컴파일 시점에 import를 해석한다. 미설치 플러그인의 클래스를 import 하면 이 스크립트
// 자체가 컴파일되지 않아 설치 코드에 도달조차 못 한다. 플러그인이 0개인 인스턴스에서 실제로
// 그랬다(실측: import 4개 unable to resolve class). 그래서 여기서는 Jenkins core API만 쓰고,
// 플러그인 클래스가 필요한 작업은 2단계(jenkins-setup.groovy)로 분리했다.
// 1단계에서 동적 설치한 클래스는 재시작 없이 2단계에서 보인다(실측).
//
// ── 반환 ─────────────────────────────────────────────────────────────────────
// jenkins-setup.groovy와 같은 규약이다 — 마지막 줄에 SIXMEN_RESULT: 접두사 + JSON 한 줄.

import groovy.json.JsonOutput
import jenkins.model.Jenkins

String notificationPlugin = 'notification'
// notification: 빌드 결과를 우리 수신 엔드포인트로 보낸다.
// credentials/plain-credentials: 수신 URL을 평문으로 두지 않고 Credential에 담아
//   UrlType.SECRET으로 참조하기 위해 필요하다. 없으면 웹훅 주입 자체가 불가능하다.
def required = ['credentials', 'plain-credentials', notificationPlugin]

def jenkins = Jenkins.get()
def before = jenkins.pluginManager.getPlugin(notificationPlugin)
boolean notificationWasActive = (before != null && before.isActive())

boolean sitesUpdated = false
required.each { String name ->
    def installed = jenkins.pluginManager.getPlugin(name)
    if (installed != null && installed.isActive()) {
        return
    }
    // Why: updateAllSites()는 update center 메타데이터 전체를 받아온다(실측 0~3.2초 — Jenkins가
    // 최근에 갱신했으면 즉시 끝난다). 설치가 실제로 필요할 때 한 번만 부른다.
    if (!sitesUpdated) {
        jenkins.updateCenter.updateAllSites()
        sitesUpdated = true
    }
    def available = jenkins.updateCenter.getPlugin(name)
    if (available == null) {
        throw new IllegalStateException(
                "'${name}' plugin not found in update center. Check Jenkins update center connectivity.")
    }
    // deploy(true) = 의존성 포함 동적 설치(재시작 없음). get()으로 완료까지 기다린다.
    available.deploy(true).get()
}

def after = jenkins.pluginManager.getPlugin(notificationPlugin)
def result = [:]
// Why: 연동 상태(ACTIVE/PENDING_PLUGIN)는 notification 기준이다 — 웹훅 발신에 그것이 필요하고,
// GET /connection의 재확인도 그것만 본다. credentials 계열이 활성이 아니면 2단계가 컴파일에
// 실패해 연동 전체가 실패하므로 여기서 따로 알릴 필요가 없다.
result.pluginActive = (after != null && after.isActive())
result.pluginAction = notificationWasActive ? 'already-installed' : 'installed'

println('SIXMEN_RESULT:' + JsonOutput.toJson(result))
