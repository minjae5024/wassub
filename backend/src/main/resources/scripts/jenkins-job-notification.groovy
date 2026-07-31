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

import com.tikal.hudson.plugins.notification.Endpoint
import com.tikal.hudson.plugins.notification.Format
import com.tikal.hudson.plugins.notification.HudsonNotificationProperty
import com.tikal.hudson.plugins.notification.Protocol
import com.tikal.hudson.plugins.notification.UrlInfo
import com.tikal.hudson.plugins.notification.UrlType
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import hudson.model.Job
import jenkins.model.Jenkins

def params = new JsonSlurper().parseText(
        new String(Base64.decoder.decode('__PARAMS_BASE64__'), 'UTF-8'))

String action = params.action
String credentialId = params.credentialId
List<String> targets = (params.jobNames ?: []) as List
String event = params.event ?: 'finalized'
int loglines = (params.loglines ?: 0) as int

def jenkins = Jenkins.get()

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

def jobs = jenkins.getAllItems(Job)
def result = [action: action, jobs: []]

jobs.each { Job job ->
    String fullName = job.fullName
    boolean selected = targets.contains(fullName)

    String outcome
    switch (action) {
        case 'LIST':
            outcome = 'listed'
            break
        case 'SYNC':
            outcome = apply(job, selected)
            break
        case 'ADD':
            outcome = selected ? apply(job, true) : 'skipped'
            break
        case 'REMOVE':
            outcome = selected ? apply(job, false) : 'skipped'
            break
        default:
            throw new IllegalArgumentException("Unknown action: ${action}")
    }

    def current = job.getProperty(HudsonNotificationProperty)
    result.jobs << [
            name    : fullName,
            injected: (current?.endpoints ?: []).any { isOurs(it) },
            outcome : outcome,
    ]
}

println('SIXMEN_RESULT:' + JsonOutput.toJson(result))
