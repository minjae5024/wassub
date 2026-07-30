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
        
        // 1. 이번 Push/MR의 변경 사항을 감지하여 동적 대기 목록 구성
        def expectedJobs = []
        if (!isWebhook) {
            // 수동 빌드는 상대방 빌드를 대기하지 않음
            expectedJobs.add(jobName)
        } else {
            // GitLab 변경 감지 명령어 실행 (Jenkinsfile과 동일한 방식)
            def diffCmd = (jenkinsEnv.gitlabMergeRequestIid && jenkinsEnv.gitlabTargetBranch) ?
                "git diff --name-only origin/${jenkinsEnv.gitlabTargetBranch}...HEAD" :
                "git diff-tree --no-commit-id --name-only -r -m HEAD"
            
            def changedFiles = ""
            try {
                changedFiles = sh(script: diffCmd, returnStdout: true).trim()
            } catch (e) {
                echo "⚠️ 변경 사항 조회 실패: ${e.message}"
            }
            
            def prefix = (jobGroup == "CI") ? "ci" : "cd"
            def hasFe = changedFiles.contains('frontend/') || changedFiles.contains('infra/')
            def hasBe = changedFiles.contains('backend/') || changedFiles.contains('infra/')
            
            if (hasFe) expectedJobs.add("fe-${prefix}")
            if (hasBe) expectedJobs.add("be-${prefix}")
            
            // 변경 사항 분석이 모호하거나 없는 경우 fallback으로 본인만 등록
            if (expectedJobs.isEmpty()) {
                expectedJobs.add(jobName)
            }
        }
        
        echo "📝 알림 기대 대상 빌드 목록: ${expectedJobs}"
        
        def results = [:]
        results[jobName] = [status: status, url: buildUrl]
        
        // 다른 기대되는 상대 작업들이 모두 완료되었는지 체크
        def otherJobs = expectedJobs.findAll { it != jobName }
        def allOthersFinished = true
        
        for (otherJob in otherJobs) {
            def otherStatusFile = "${statusDir}/${otherJob}.status"
            def otherExists = sh(script: "test -f ${otherStatusFile} && echo 'yes' || echo 'no'", returnStdout: true).trim() == 'yes'
            
            if (otherExists) {
                def content = sh(script: "cat ${otherStatusFile}", returnStdout: true).trim()
                def parts = content.split('\\|')
                def otherStatus = parts[0]
                def otherUrl = parts.size() > 1 ? parts[1] : ""
                
                results[otherJob] = [status: otherStatus, url: otherUrl]
                
                if (otherStatus == 'RUNNING') {
                    allOthersFinished = false
                }
            } else {
                // 기대하는 상대 작업의 상태 파일이 아예 없다면 아직 실행 전이거나 기동 지연 중
                allOthersFinished = false
                results[otherJob] = [status: 'RUNNING', url: '']
            }
        }
        
        if (!allOthersFinished) {
            // 아직 완료되지 않은 기대 작업이 있다면 알림 발송을 상대방에게 위임하고 조기 종료
            echo "⏳ 다른 대기 중인 파이프라인(${otherJobs})이 진행 중이거나 아직 시작되지 않았습니다. 알림 발송을 상대방에게 위임합니다."
            return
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
