// jenkins-job-notification.groovy
//
// 연동 이후 반복 실행되는 작업: job별 Notification 엔드포인트 조회·주입·제거.
// setup 스크립트와 분리한 이유는 ADR-0010 결정 6 참고 — job은 연동 후에도 추가·삭제되므로
// 주입은 사용자가 필요할 때마다 다시 호출해야 한다.
//
// 파라미터 주입 방식과 SIXMEN_RESULT 반환 규약은 jenkins-setup.groovy와 같다.
//
// action:
//   LIST   — 전체 job과 우리 엔드포인트 주입 여부
//   SYNC   — jobNames에 있는 job은 주입, 나머지 job에서는 우리 엔드포인트 제거
//   ADD    — jobNames의 job에만 주입 (다른 job은 건드리지 않음)
//   REMOVE — jobNames의 job에서만 제거
//
// ── 반환 구조 ────────────────────────────────────────────────────────────────
//   jobs[]       주입 대상이 될 수 있는 아이템(= Job). itemType·recomputed·outcome 포함
//   containers[] Job이 아니어서 주입 대상이 아닌 아이템(Folder/Multibranch/OrgFolder)
//
// containers를 함께 주는 이유: 사용자 화면에서 Multibranch가 목록에 없으면 "왜 내 파이프라인이
// 안 보이지"가 된다. 주입 대상이 아니라는 사실 자체를 알려줘야 한다. 하위 브랜치 job은
// jobs[]에 recomputed=true로 들어온다.

import com.cloudbees.plugins.credentials.CredentialsProvider
import com.cloudbees.plugins.credentials.CredentialsScope
import com.cloudbees.plugins.credentials.SystemCredentialsProvider
import com.cloudbees.plugins.credentials.domains.Domain
import com.tikal.hudson.plugins.notification.Endpoint
import com.tikal.hudson.plugins.notification.Format
import com.tikal.hudson.plugins.notification.HudsonNotificationProperty
import com.tikal.hudson.plugins.notification.Protocol
import com.tikal.hudson.plugins.notification.UrlInfo
import com.tikal.hudson.plugins.notification.UrlType
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import hudson.model.Item
import hudson.model.Job
import hudson.util.Secret
import jenkins.model.Jenkins
import org.jenkinsci.plugins.plaincredentials.impl.StringCredentialsImpl

def params = new JsonSlurper().parseText(
        new String(Base64.decoder.decode('__PARAMS_BASE64__'), 'UTF-8'))

String action = params.action
String credentialId = params.credentialId
List<String> targets = (params.jobNames ?: []) as List
String event = params.event ?: 'finalized'
int loglines = (params.loglines ?: 0) as int
/** 주어지면 job을 건드리기 전에 Credential을 이 값으로 맞춘다. 비어 있으면 건너뛴다. */
String webhookUrl = params.webhookUrl ?: ''

def jenkins = Jenkins.get()

/** Multibranch가 계산해 만든 브랜치 job에 붙는 property. */
final String BRANCH_JOB_PROPERTY = 'org.jenkinsci.plugins.workflow.multibranch.BranchJobProperty'

/**
 * 아이템 클래스를 우리가 쓰는 종류 이름으로 분류한다.
 *
 * <p>Why: 클래스 FQCN을 그대로 DB·API에 흘리면 플러그인 버전에 따라 패키지가 바뀔 때 값이
 * 깨진다. 우리가 아는 종류만 이름을 정하고 나머지는 OTHER로 모은다. OTHER일 때만 원본
 * 클래스명을 함께 실어 무엇이 왔는지 로그로 확인할 수 있게 한다.
 */
def classify = { Item item ->
    switch (item.getClass().name) {
        case 'hudson.model.FreeStyleProject': return 'FREESTYLE'
        case 'org.jenkinsci.plugins.workflow.job.WorkflowJob': return 'PIPELINE'
        case 'hudson.matrix.MatrixProject': return 'MATRIX'
        case 'hudson.maven.MavenModuleSet': return 'MAVEN'
        case 'com.cloudbees.hudson.plugins.folder.Folder': return 'FOLDER'
        case 'org.jenkinsci.plugins.workflow.multibranch.WorkflowMultiBranchProject':
            return 'MULTIBRANCH'
        case 'jenkins.branch.OrganizationFolder': return 'ORGANIZATION_FOLDER'
        default: return 'OTHER'
    }
}

/**
 * Multibranch가 인덱싱으로 재계산하는 job인지.
 *
 * <p>주입은 되지만 재인덱싱 후에도 남는지는 검증되지 않았다(2026-07-31 실측 시도 실패,
 * `decisions-later.md` 참조). 호출부가 사용자에게 경고할 수 있도록 표시만 해서 넘긴다.
 */
def isRecomputed = { Job job ->
    (job.allProperties ?: []).any { it.getClass().name == BRANCH_JOB_PROPERTY }
}

/** 우리가 심은 엔드포인트인지 판별한다. Credential ID로만 식별한다. */
def isOurs = { Endpoint endpoint ->
    def info = endpoint.urlInfo
    info != null && info.urlType == UrlType.SECRET && info.urlOrId == credentialId
}

def buildEndpoint = {
    def endpoint = new Endpoint(new UrlInfo(UrlType.SECRET, credentialId))
    endpoint.protocol = Protocol.HTTP
    endpoint.format = Format.JSON
    endpoint.event = event
    endpoint.loglines = loglines
    endpoint.timeout = 30000
    endpoint.retries = 3
    endpoint.branch = '.*'
    endpoint.buildNotes = ''
    return endpoint
}

/**
 * job의 엔드포인트 목록에서 우리 것만 교체하거나 제거한다.
 * 다른 엔드포인트(팀이 직접 설정한 알림 등)는 그대로 둔다 — ADR-0010 결정 8.
 */
def apply = { Job job, boolean shouldExist ->
    def property = job.getProperty(HudsonNotificationProperty)
    def others = (property?.endpoints ?: []).findAll { !isOurs(it) }
    def next = shouldExist ? (others + [buildEndpoint()]) : others

    boolean had = (property?.endpoints ?: []).any { isOurs(it) }
    if (had == shouldExist) {
        return 'unchanged'
    }

    if (property != null) {
        job.removeProperty(HudsonNotificationProperty)
    }
    // 남는 엔드포인트가 없으면 property 자체를 두지 않는다 — 빈 property가 설정 화면에 남는다.
    if (!next.isEmpty()) {
        job.addProperty(new HudsonNotificationProperty(next))
    }
    job.save()
    return shouldExist ? 'injected' : 'removed'
}

// action 검증은 job 순회 전에 한다 — 잘못된 action으로 일부 job만 처리되면 안 된다.
if (!(action in ['LIST', 'SYNC', 'ADD', 'REMOVE'])) {
    throw new IllegalArgumentException("Unknown action: ${action}")
}

/**
 * Credential을 현재 수신 URL로 맞춘다.
 *
 * <p>Why: Credential은 연동 시점에 한 번 써넣고 그 뒤 아무도 갱신하지 않았다. 서버 주소가 바뀌면
 * 모든 job이 옛 주소로 알림을 보내며 조용히 실패한다. 주입할 때 함께 맞추면 사용자가 재연동하지
 * 않아도 복구된다(ADR-0013).
 *
 * <p>job이 몇 개든 Credential은 하나이므로 쓰기 1회로 전부 고쳐진다. 여기서 실패하면 예외를 던져
 * job 주입으로 넘어가지 않는다 — 낡은 Credential을 가리키는 엔드포인트를 심어봐야 소용없다.
 */
String credentialAction = 'skipped'
if (!webhookUrl.isEmpty()) {
    def store = CredentialsProvider.lookupStores(jenkins).find {
        it instanceof SystemCredentialsProvider.StoreImpl
    }
    if (store == null) {
        throw new IllegalStateException('System credentials store not found.')
    }
    def domain = Domain.global()
    def existing = store.getCredentials(domain).find { it.id == credentialId }
    def credential = new StringCredentialsImpl(
            CredentialsScope.GLOBAL, credentialId, 'SSAFY Dashboard webhook URL',
            Secret.fromString(webhookUrl))

    if (existing == null) {
        if (!store.addCredentials(domain, credential)) {
            throw new IllegalStateException("Failed to add credential '${credentialId}'.")
        }
        credentialAction = 'created'
    } else {
        if (!store.updateCredentials(domain, existing, credential)) {
            throw new IllegalStateException("Failed to update credential '${credentialId}'.")
        }
        credentialAction = 'updated'
    }
}

def jobs = jenkins.getAllItems(Job)
def result = [action: action, credentialAction: credentialAction, jobs: [], containers: []]

jobs.each { Job job ->
    String fullName = job.fullName
    boolean selected = targets.contains(fullName)

    def row = [
            name      : fullName,
            itemType  : classify(job),
            recomputed: isRecomputed(job),
    ]
    if (row.itemType == 'OTHER') {
        row.rawClass = job.getClass().name
    }

    // Why: job 하나가 실패해도 나머지는 처리한다. 전건 주입에서 예외가 스크립트 전체를
    // 중단시키면, 앞서 저장된 job은 Jenkins에 반영됐는데 호출부는 실패만 받아 DB와 어긋난다.
    try {
        switch (action) {
            case 'LIST':
                row.outcome = 'listed'
                break
            case 'SYNC':
                row.outcome = apply(job, selected)
                break
            case 'ADD':
                row.outcome = selected ? apply(job, true) : 'skipped'
                break
            case 'REMOVE':
                row.outcome = selected ? apply(job, false) : 'skipped'
                break
        }
    } catch (Exception exception) {
        row.outcome = 'failed'
        row.error = "${exception.getClass().simpleName}: ${exception.message}"
    }

    def current = job.getProperty(HudsonNotificationProperty)
    row.injected = (current?.endpoints ?: []).any { isOurs(it) }
    result.jobs << row
}

// Job이 아닌 아이템 — JobProperty를 붙일 수 없어 주입 대상이 되지 않는다.
jenkins.getAllItems(Item).findAll { !(it instanceof Job) }.each { Item item ->
    def row = [name: item.fullName, itemType: classify(item)]
    if (row.itemType == 'OTHER') {
        row.rawClass = item.getClass().name
    }
    result.containers << row
}

println('SIXMEN_RESULT:' + JsonOutput.toJson(result))
