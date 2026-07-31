// jenkins-setup.groovy
//
// 연동(connect) 시점 1회성 작업: Notification 플러그인 보장 + Webhook Credential upsell(upsert).
// Jenkins Script Console(POST /scriptText)에서 실행된다.
//
// ── 파라미터 주입 방식 ────────────────────────────────────────────────────────
// Script Console은 스크립트 텍스트 하나만 받고 바인딩을 지원하지 않는다. 그래서 파라미터를
// __PARAMS_BASE64__ 자리에 base64(JSON)로 치환해 넣는다.
// base64 알파벳(A-Z a-z 0-9 + / =)은 Groovy 문자열 리터럴을 벗어날 수 없으므로 값이 아무리
// 이상해도 코드로 해석되지 않는다 — 문자열을 그대로 이어붙이면 Groovy 주입이 된다.
//
// ── 반환 ─────────────────────────────────────────────────────────────────────
// 마지막 줄에 SIXMEN_RESULT: 접두사를 붙인 JSON 한 줄을 출력한다.
// Script Console은 스크립트가 예외를 던져도 HTTP 200 + 스택트레이스 본문을 주기 때문에,
// 호출부는 이 접두사가 있는지로 성공을 판정한다. 상태코드로는 판정할 수 없다.

import com.cloudbees.plugins.credentials.CredentialsProvider
import com.cloudbees.plugins.credentials.CredentialsScope
import com.cloudbees.plugins.credentials.SystemCredentialsProvider
import com.cloudbees.plugins.credentials.domains.Domain
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import hudson.util.Secret
import jenkins.model.Jenkins
import org.jenkinsci.plugins.plaincredentials.impl.StringCredentialsImpl

def params = new JsonSlurper().parseText(
        new String(Base64.decoder.decode('__PARAMS_BASE64__'), 'UTF-8'))

String credentialId = params.credentialId
String webhookUrl = params.webhookUrl
String pluginName = 'notification'

def jenkins = Jenkins.get()
def result = [:]

// ── ① Notification 플러그인 보장 ─────────────────────────────────────────────
def installed = jenkins.pluginManager.getPlugin(pluginName)
if (installed != null && installed.isActive()) {
    result.pluginActive = true
    result.pluginAction = 'already-installed'
} else {
    def updateCenter = jenkins.updateCenter
    updateCenter.updateAllSites()
    def available = updateCenter.getPlugin(pluginName)
    if (available == null) {
        throw new IllegalStateException(
                "'${pluginName}' plugin not found in update center. Check Jenkins update center connectivity.")
    }
    // deploy(true) = 의존성 포함 동적 설치(재시작 없음). get()으로 완료까지 기다린다.
    available.deploy(true).get()
    def after = jenkins.pluginManager.getPlugin(pluginName)
    result.pluginActive = (after != null && after.isActive())
    result.pluginAction = 'installed'
}

// ── ② Webhook Credential upsert ──────────────────────────────────────────────
// Why: 폼 API(createCredentials)는 같은 ID가 있으면 조용히 무시하고 302를 준다. 재연동으로
// secret이 바뀌면 Jenkins는 옛 값을 유지해 모든 웹훅이 거부된다. 여기서는 명시적으로 갱신한다.
def store = CredentialsProvider.lookupStores(jenkins).find {
    it instanceof SystemCredentialsProvider.StoreImpl
}
if (store == null) {
    throw new IllegalStateException('System credentials store not found.')
}

def domain = Domain.global()
def existing = store.getCredentials(domain).find { it.id == credentialId }
def credential = new StringCredentialsImpl(
        CredentialsScope.GLOBAL, credentialId, 'SSAFY Dashboard webhook URL', Secret.fromString(webhookUrl))

if (existing == null) {
    if (!store.addCredentials(domain, credential)) {
        throw new IllegalStateException("Failed to add credential '${credentialId}'.")
    }
    result.credentialAction = 'created'
} else {
    if (!store.updateCredentials(domain, existing, credential)) {
        throw new IllegalStateException("Failed to update credential '${credentialId}'.")
    }
    result.credentialAction = 'updated'
}

println('SIXMEN_RESULT:' + JsonOutput.toJson(result))
