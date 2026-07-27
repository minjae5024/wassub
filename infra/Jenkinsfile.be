// Trigger test commit for name-based lookup and LF eol
pipeline {
    agent any

    stages {
        stage('Prepare Env') {
            steps {
                script {
                    def branch = env.GIT_BRANCH ?: env.BRANCH_NAME ?: ''
                    def credentialId = 'dev-env-file'

                    if (branch.contains('main') || branch.contains('master')) {
                        credentialId = 'prod-env-file'
                    }

                    try {
                        withCredentials([file(credentialsId: credentialId, variable: 'ENV_FILE')]) {
                            sh 'cp $ENV_FILE infra/.env'
                        }
                    } catch (Exception e) {
                        echo "⚠️ Jenkins Credentials (${credentialId}) 로드에 실패했습니다: ${e.getMessage()}"
                        if (!fileExists('infra/.env')) {
                            echo "ℹ️ 템플릿(infra/.env.template)을 복사하여 기본값으로 대체합니다."
                            sh 'cp infra/.env.template infra/.env || true'
                        }
                    }
                }
            }
        }

        // 0. 백엔드/인프라 변경 사항 체크
        stage('Check Changes') {
            steps {
                script {
                    if (env.gitlabMergeRequestIid) {
                        echo "🚀 [RUNNING] MR #${env.gitlabMergeRequestIid} 감지 - GitLab 커밋 상태를 RUNNING으로 업데이트합니다."
                        updateGitlabCommitStatus name: 'jenkins-build', state: 'running'
                    } else {
                        echo "ℹ️ [RUNNING] 일반 Push 또는 수동 빌드입니다."
                    }

                    def changedFiles = sh(
                        script: 'git diff-tree --no-commit-id --name-only -r -m HEAD',
                        returnStdout: true
                    ).trim()

                    echo "📝 이번 Push로 변경된 파일 목록:\n${changedFiles}"

                    boolean beChanged = changedFiles.contains('backend/')
                    boolean infraChanged = changedFiles.contains('infra/')

                    if (!beChanged && !infraChanged) {
                        echo "⏩ [SKIP] backend/ 또는 infra/ 변경 사항이 없습니다. 파이프라인을 종료합니다."
                        currentBuild.result = 'SUCCESS'
                        return
                    }
                }
            }
        }
		
        // 1. Backend 테스트 및 JUnit 리포트 수집
        stage('Backend Test') {
            when {
                expression {
                    return sh(script: "git diff-tree --no-commit-id --name-only -r -m HEAD | grep -q '^backend/'", returnStatus: true) == 0
                }
            }
            steps {
                dir('backend') {
                    sh 'chmod +x ./gradlew'
                    sh './gradlew test'
                }
            }
            post {
                always {
                    junit 'backend/build/test-results/test/*.xml'
                }
            }
        }

        // 2. Backend 빌드
        stage('Backend Build') {
            when {
                expression {
                    return sh(script: "git diff-tree --no-commit-id --name-only -r -m HEAD | grep -q '^backend/'", returnStatus: true) == 0
                }
            }
            steps {
                dir('backend') {
                    sh 'chmod +x ./gradlew'
                    sh './gradlew clean build -x test'
                }
            }
        }

        // 3. 배포 처리
        stage('Deploy') {
            when {
                expression {
                    return sh(script: "git diff-tree --no-commit-id --name-only -r -m HEAD | grep -E -q '^(backend/|infra/)'", returnStatus: true) == 0
                }
            }
            steps {
                script {
                    def branch = env.GIT_BRANCH ?: env.BRANCH_NAME ?: ''
                    def project = ""
                    def file = ""

                    if (branch.contains('main') || branch.contains('master')) {
                        echo "🚀 [PROD] main 브랜치 백엔드 배포"
                        project = "project-main"
                        file = "infra/docker-compose.prod.yml"
                    } 
                    else if (branch.contains('develop') || branch.contains('dev') || branch.contains('jenkins') || branch.contains('config')) {
                        echo "🛠️ [DEV] 개발/테스트 브랜치 백엔드 배포"
                        project = "project-dev"
                        file = "infra/docker-compose.dev.yml"
                    }

                    if (project) {
                        sh "docker build -t ${project}-backend:latest backend"
                        sh "docker-compose --env-file infra/.env -p ${project} -f ${file} up -d backend"
                        sh 'curl --unix-socket /var/run/docker.sock -X POST http://localhost/images/prune || true'
                        
                        // 헬스체크 검증 단계 추가
                        echo "🔍 배포 완료 후 백엔드 컨테이너 헬스체크 진행..."
                        sh """
                        i=1
                        while [ \$i -le 30 ]; do
                            status_line=\$(docker-compose --env-file infra/.env -p ${project} -f ${file} ps -a backend | grep -v -E "Name|NAME|---" | head -n 1 || echo "")
                            if [ -z "\$status_line" ]; then
                                echo "❌ 백엔드 컨테이너 상태를 확인할 수 없습니다."
                                exit 1
                            fi

                            if ! echo "\$status_line" | grep -E -q "Up|running"; then
                                echo "❌ 백엔드 컨테이너가 실행 중이 아닙니다 (즉시 종료/크래시 발생)."
                                echo "상태 상세: \$status_line"
                                echo "===== 백엔드 컨테이너 에러 로그 출력 ====="
                                docker-compose --env-file infra/.env -p ${project} -f ${file} logs --tail=100 backend
                                echo "========================================="
                                exit 1
                            fi

                            if echo "\$status_line" | grep -q "healthy"; then
                                echo "✅ 백엔드가 성공적으로 정상 구동되었습니다! (Status: healthy)"
                                exit 0
                            fi
                            echo "⏳ 대기 중... (현재 상태: \$status_line, 경과: \$((\$i * 5))초)"
                            i=\$((\$i + 1))
                            sleep 5
                        done
                        echo "❌ 헬스체크 시간 초과로 실패 처리합니다."
                        echo "===== 백엔드 컨테이너 타임아웃 로그 출력 ====="
                        docker-compose --env-file infra/.env -p ${project} -f ${file} logs --tail=100 backend
                        echo "============================================="
                        exit 1
                        """
                    }
                }
            }
        }
    }

    post {
        success {
            script {
                if (env.gitlabMergeRequestIid) {
                    echo "✅ [SUCCESS] MR #${env.gitlabMergeRequestIid} - GitLab 커밋 상태를 SUCCESS로 업데이트합니다."
                    updateGitlabCommitStatus name: 'jenkins-build', state: 'success'
                } else {
                    echo "ℹ️ [SUCCESS] 일반 Push 또는 수동 빌드입니다. GitLab MR 상태 업데이트를 건너뜁니다."
                }
            }
        }
        failure {
            script {
                if (env.gitlabMergeRequestIid) {
                    echo "❌ [FAILURE] MR #${env.gitlabMergeRequestIid} - GitLab 커밋 상태를 FAILED로 업데이트합니다."
                    updateGitlabCommitStatus name: 'jenkins-build', state: 'failed'
                } else {
                    echo "ℹ️ [FAILURE] 일반 Push 또는 수동 빌드입니다. GitLab MR 상태 업데이트를 건너뜁니다."
                }
            }
        }
        aborted {
            script {
                if (env.gitlabMergeRequestIid) {
                    echo "⚠️ [ABORTED] MR #${env.gitlabMergeRequestIid} - GitLab 커밋 상태를 CANCELED로 업데이트합니다."
                    updateGitlabCommitStatus name: 'jenkins-build', state: 'canceled'
                } else {
                    echo "ℹ️ [ABORTED] 일반 Push 또는 수동 빌드입니다. GitLab MR 상태 업데이트를 건너뜁니다."
                }
            }
        }
    }
}