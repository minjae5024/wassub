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
        
        // 다른 병렬 파이프라인의 완료를 최대 3분(180초) 대기하는 폴링 루프
        def timeoutSeconds = 180
        def checkIntervalSeconds = 10
        def elapsed = 0
        def anyRunning = true
        def results = [:]
        
        while (anyRunning && elapsed < timeoutSeconds) {
            anyRunning = false
            def files = sh(script: "ls ${statusDir}/*.status 2>/dev/null || true", returnStdout: true).trim().split('\n')
            results = [:]
            
            def expectedJobs = (jobGroup == "CI") ? ['fe-ci', 'be-ci'] : ['fe-cd', 'be-cd']
            def registeredJobs = []
            
            for (file in files) {
                if (file.trim() == "") continue
                def name = file.substring(file.lastIndexOf('/') + 1, file.lastIndexOf('.status'))
                registeredJobs.add(name)
                def content = sh(script: "cat ${file}", returnStdout: true).trim()
                def parts = content.split('\\|')
                def jobStatus = parts[0]
                def jobUrl = parts.size() > 1 ? parts[1] : ""
                
                if (jobStatus == 'RUNNING') {
                    anyRunning = true
                }
                results[name] = [status: jobStatus, url: jobUrl]
            }
            
            // 기대 작업 목록 중 미등록된 작업이 있다면 아직 실행 중/대기 중인 것으로 간주
            for (expected in expectedJobs) {
                if (!registeredJobs.contains(expected)) {
                    anyRunning = true
                    results[expected] = [status: 'RUNNING', url: '']
                }
            }
            
            if (anyRunning && elapsed < timeoutSeconds) {
                echo "⏳ 타 파이프라인의 빌드 완료 대기 중... (경과: ${elapsed}초 / 최대 180초)"
                sh "sleep ${checkIntervalSeconds}"
                elapsed += checkIntervalSeconds
            }
        }
        
        if (anyRunning) {
            echo "⚠️ 타 파이프라인 대기 타임아웃(3분 초과). 현재 수집된 상태만 취합하여 알림을 발송합니다."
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
