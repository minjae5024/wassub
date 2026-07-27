import groovy.json.JsonOutput

return [
    recordStart: { String jobName, Map jenkinsEnv ->
        def uniqueId = jenkinsEnv.GIT_COMMIT ?: jenkinsEnv.gitlabMergeRequestIid ?: 'manual'
        if (uniqueId == 'manual') return
        
        def statusDir = "/tmp/jenkins_status/${uniqueId}"
        sh "mkdir -p ${statusDir}"
        sh "echo 'RUNNING|${jenkinsEnv.BUILD_URL ?: ""}' > ${statusDir}/${jobName}.status"
    },
    
    recordStatusAndNotify: { String jobGroup, String jobName, String status, Map jenkinsEnv ->
        def uniqueId = jenkinsEnv.GIT_COMMIT ?: jenkinsEnv.gitlabMergeRequestIid ?: 'manual'
        if (uniqueId == 'manual') {
            echo "⚠️ Commit Hash가 없어 개별 알림을 전송하거나 알림을 생략합니다."
            return
        }
        
        def statusDir = "/tmp/jenkins_status/${uniqueId}"
        sh "mkdir -p ${statusDir}"
        
        def buildUrl = jenkinsEnv.BUILD_URL ?: ""
        sh "echo '${status}|${buildUrl}' > ${statusDir}/${jobName}.status"
        
        // 현재 디렉토리 내의 모든 status 파일 읽기
        def files = sh(script: "ls ${statusDir}/*.status", returnStdout: true).trim().split('\n')
        def results = [:]
        def anyRunning = false
        
        for (file in files) {
            if (file.trim() == "") continue
            def name = file.substring(file.lastIndexOf('/') + 1, file.lastIndexOf('.status'))
            def content = sh(script: "cat ${file}", returnStdout: true).trim()
            def parts = content.split('\\|')
            def jobStatus = parts[0]
            def jobUrl = parts.size() > 1 ? parts[1] : ""
            
            if (jobStatus == 'RUNNING') {
                anyRunning = true
            }
            results[name] = [status: jobStatus, url: jobUrl]
        }
        
        // 아직 실행 중인 다른 작업이 있다면 알림 전송 보류
        if (anyRunning) {
            echo "⏳ 다른 파이프라인이 아직 실행 중입니다. 알림 전송을 대기합니다."
            return
        }
        
        // 모든 파이프라인이 종료된 경우 취합하여 Mattermost 전송
        def color = "#2EB886"
        def title = "🟢 [${jobGroup}] 모든 파이프라인 성공"
        def text = "#### **FE/BE ${jobGroup} 파이프라인이 전부 성공적으로 완료되었습니다.**"
        
        def failedJobs = []
        results.each { name, info ->
            if (info.status != 'SUCCESS') {
                failedJobs.add(name)
            }
        }
        
        if (!failedJobs.isEmpty()) {
            color = "#A30200"
            title = "🔴 [${jobGroup}] 일부 파이프라인 실패 발생"
            text = "#### **FE/BE ${jobGroup} 파이프라인 중 일부가 실패했습니다.**\n"
            
            failedJobs.each { name ->
                def info = results[name]
                text += "- **${name}**: 빌드 결과 (${info.status}) -> [상세 로그 확인하기](${info.url}console)\n"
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
                                value: uniqueId.take(8),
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
