import groovy.json.JsonOutput

return [
    recordStart: { String jobName, Map jenkinsEnv ->
        def isWebhook = jenkinsEnv.gitlabMergeRequestIid || jenkinsEnv.gitlabBranch
        def uniqueId = isWebhook ? (jenkinsEnv.gitlabMergeRequestIid ?: jenkinsEnv.GIT_COMMIT) : "manual-${jobName}-${jenkinsEnv.BUILD_NUMBER}"
        if (uniqueId == null || uniqueId == '') return
        
        def statusDir = "/tmp/jenkins_status/${uniqueId}"
        sh "mkdir -p ${statusDir}"
        sh "echo 'RUNNING|${jenkinsEnv.BUILD_URL ?: ""}' > ${statusDir}/${jobName}.status"
    },
    
    recordStatusAndNotify: { String jobGroup, String jobName, String status, Map jenkinsEnv ->
        def isWebhook = jenkinsEnv.gitlabMergeRequestIid || jenkinsEnv.gitlabBranch
        def uniqueId = isWebhook ? (jenkinsEnv.gitlabMergeRequestIid ?: jenkinsEnv.GIT_COMMIT) : "manual-${jobName}-${jenkinsEnv.BUILD_NUMBER}"
        if (uniqueId == null || uniqueId == '') {
            echo "⚠️ 빌드 고유 식별자가 없어 알림을 생략합니다."
            return
        }
        
        def statusDir = "/tmp/jenkins_status/${uniqueId}"
        sh "mkdir -p ${statusDir}"
        
        def buildUrl = jenkinsEnv.BUILD_URL ?: ""
        sh "echo '${status}|${buildUrl}' > ${statusDir}/${jobName}.status"
        
        // 다른 병렬 파이프라인(예: fe-ci ↔ be-ci)의 실행 상태를 파악하여 알림 결합 제어
        def expectedJobs = (jobGroup == "CI") ? ['fe-ci', 'be-ci'] : ['fe-cd', 'be-cd']
        def otherJob = expectedJobs.find { it != jobName }
        def otherStatusFile = "${statusDir}/${otherJob}.status"
        
        // 1. 상대 작업의 상태 파일 존재 여부 확인 (기동 딜레이를 감안해 최대 10초 대기)
        def otherExists = sh(script: "test -f ${otherStatusFile} && echo 'yes' || echo 'no'", returnStdout: true).trim() == 'yes'
        if (!otherExists) {
            echo "⏳ 상대 작업(${otherJob})의 기동 지연 여부를 최대 10초간 대기하며 검사합니다."
            sh "sleep 10"
            otherExists = sh(script: "test -f ${otherStatusFile} && echo 'yes' || echo 'no'", returnStdout: true).trim() == 'yes'
        }
        
        def results = [:]
        results[jobName] = [status: status, url: buildUrl]
        
        if (otherExists) {
            // 상대 작업의 상태 정보 로드
            def content = sh(script: "cat ${otherStatusFile}", returnStdout: true).trim()
            def parts = content.split('\\|')
            def otherStatus = parts[0]
            def otherUrl = parts.size() > 1 ? parts[1] : ""
            results[otherJob] = [status: otherStatus, url: otherUrl]
            
            if (otherStatus == 'RUNNING') {
                // 💡 핵심: 상대방이 현재 실행 중이므로, 알림 발송은 상대방 완료 시점으로 전적으로 위임하고 본 파이프라인은 즉시 종료합니다 (대기 시간 0초).
                echo "⏳ 상대 작업(${otherJob})이 현재 실행 중입니다. 알림 전송을 위임하고 본 파이프라인을 즉시 종료합니다 (대기 시간 없음)."
                return
            }
            // 상대방이 이미 종료되었으면(SUCCESS/FAILURE 등) 본 작업이 결합하여 Mattermost 알림을 최종 전송합니다.
        } else {
            // 10초 대기 후에도 상대 작업 파일이 없다면, 단독 빌드로 인지하여 단독 알림을 즉시 발송합니다.
            echo "ℹ️ 상대 작업(${otherJob})이 기동되지 않았습니다. 단독 빌드로 인지하여 즉시 알림을 발송합니다."
            results[otherJob] = [status: 'NOT_RUN', url: '']
        }
        
        // 🔒 중복 알림 발송을 방지하기 위한 원자적(Atomic) 락 획득 시도
        def gotLock = sh(script: "mkdir ${statusDir}/lock 2>/dev/null", returnStatus: true) == 0
        if (!gotLock) {
            echo "ℹ️ 다른 파이프라인에서 이미 알림을 전송 중이거나 완료했습니다. 알림 전송을 건너뜁니다."
            return
        }
        
        // 모든 파이프라인이 종료된 경우 취합하여 Mattermost 전송
        def color = "#2EB886"
        def title = "🟢 [${jobGroup}] 모든 파이프라인 성공"
        
        def text = ""
        if (isWebhook) {
            text = "#### **FE/BE ${jobGroup} 파이프라인이 전부 성공적으로 완료되었습니다.**\n"
        } else {
            text = "#### **수동 실행된 [${jobName}] 빌드가 성공적으로 완료되었습니다.**\n"
        }
        
        results.each { name, info ->
            text += "- **${name}**: 빌드 결과 (${info.status})\n"
        }
        
        def failedJobs = []
        results.each { name, info ->
            if (info.status != 'SUCCESS') {
                failedJobs.add(name)
            }
        }
        
        if (!failedJobs.isEmpty()) {
            color = "#A30200"
            if (isWebhook) {
                title = "🔴 [${jobGroup}] 일부 파이프라인 실패 발생"
                text = "#### **FE/BE ${jobGroup} 파이프라인 중 일부가 실패했습니다.**\n"
            } else {
                title = "🔴 [${jobGroup}] 수동 빌드 실패 발생"
                text = "#### **수동 실행된 [${jobName}] 빌드가 실패했습니다.**\n"
            }
            
            results.each { name, info ->
                if (info.status == 'SUCCESS') {
                    text += "- **${name}**: 빌드 결과 (${info.status})\n"
                } else {
                    text += "- **${name}**: 빌드 결과 (${info.status}) -> [상세 로그 확인하기](${info.url}console)\n"
                }
            }
        }
        
        def branchName = ""
        if (jenkinsEnv.gitlabMergeRequestIid) {
            branchName = "${jenkinsEnv.gitlabSourceBranch ?: 'unknown'} ➡️ ${jenkinsEnv.gitlabTargetBranch ?: 'unknown'}"
        } else {
            branchName = (jenkinsEnv.GIT_BRANCH ?: "").replace("origin/", "") ?: "unknown"
        }
        
        def triggerUser = jenkinsEnv.gitlabUserName ?: "System"
        if (triggerUser == "System") {
            try {
                triggerUser = sh(script: "git log -1 --format='%an'", returnStdout: true).trim()
            } catch (e) {
                triggerUser = "System / Push"
            }
        }
        
        // 💬 커밋 메시지 또는 MR 제목 동적 수집
        def messageTitle = "📝 Commit Message"
        def messageValue = ""
        if (jenkinsEnv.gitlabMergeRequestIid && jenkinsEnv.gitlabMergeRequestTitle) {
            messageTitle = "💬 MR Title"
            messageValue = jenkinsEnv.gitlabMergeRequestTitle
        } else {
            try {
                messageValue = sh(script: "git log -1 --format='%s'", returnStdout: true).trim()
            } catch (e) {
                messageValue = "N/A"
            }
        }
        
        def commitHash = ""
        try {
            commitHash = sh(script: "git rev-parse HEAD", returnStdout: true).trim().take(8)
        } catch (e) {
            commitHash = jenkinsEnv.GIT_COMMIT ? jenkinsEnv.GIT_COMMIT.take(8) : "N/A"
        }
        
        withCredentials([string(credentialsId: 'MATTERMOST_WEBHOOK_URL', variable: 'MM_WEBHOOK_URL')]) {
            def payloadMap = [
                username: "Jenkins Bot",
                icon_url: "https://www.jenkins.io/images/logos/jenkins/jenkins.png",
                attachments: [
                    [
                        color: color,
                        title: title,
                        title_link: jenkinsEnv.BUILD_URL ?: '',
                        text: text,
                        fields: [
                            [
                                title: "📍 Commit Hash",
                                value: commitHash,
                                short: true
                            ],
                            [
                                title: "🌿 Branch / MR",
                                value: branchName,
                                short: true
                            ],
                            [
                                title: "👤 Triggered By",
                                value: triggerUser,
                                short: true
                            ],
                            [
                                title: messageTitle,
                                value: messageValue,
                                short: false
                            ]
                        ]
                    ]
                ]
            ]
            
            def payload = JsonOutput.toJson(payloadMap)
            writeFile file: 'mattermost_payload.json', text: payload
            sh "curl -X POST -H 'Content-Type: application/json' -d @mattermost_payload.json \${MM_WEBHOOK_URL}"
            sh "rm -f mattermost_payload.json"
        }
        
        // 상태 공유 디렉토리 삭제
        sh "rm -rf ${statusDir}"
    }
]
