// LendBridge release pipeline (ADR-0006): build → test → scan → image → staging → approval → prod.
pipeline {
    agent {
        docker {
            image 'maven:3.9-eclipse-temurin-21'
            args '-v $HOME/.m2:/root/.m2'
        }
    }
    options {
        timestamps()
        buildDiscarder(logRotator(numToKeepStr: '30'))
        timeout(time: 45, unit: 'MINUTES')
        disableConcurrentBuilds()
    }
    environment {
        REGISTRY   = 'registry.example.lk/lending'
        IMAGE      = "${REGISTRY}/lendbridge"
        IMAGE_TAG  = "b${env.BUILD_NUMBER}"
    }
    stages {
        stage('Build & test') {
            steps {
                sh 'mvn -B -ntp clean verify'
            }
            post {
                always {
                    junit 'target/surefire-reports/*.xml'
                    archiveArtifacts artifacts: 'target/site/jacoco/**', allowEmptyArchive: true
                }
            }
        }
        stage('Dependency vulnerability scan') {
            when { anyOf { branch 'main'; buildingTag() } }
            steps {
                // Fails the build on CVSS >= 7 (high/critical).
                sh 'mvn -B -ntp org.owasp:dependency-check-maven:check -DfailBuildOnCVSS=7 -DskipTestScope=true'
            }
            post {
                always { archiveArtifacts artifacts: 'target/dependency-check-report.html', allowEmptyArchive: true }
            }
        }
        stage('Container image') {
            when { anyOf { branch 'main'; buildingTag() } }
            agent any
            steps {
                withCredentials([usernamePassword(credentialsId: 'registry-creds',
                        usernameVariable: 'REG_USER', passwordVariable: 'REG_PASS')]) {
                    sh '''
                      docker build -t "$IMAGE:$IMAGE_TAG" .
                      echo "$REG_PASS" | docker login "$REGISTRY" -u "$REG_USER" --password-stdin
                      docker push "$IMAGE:$IMAGE_TAG"
                    '''
                }
            }
        }
        stage('Deploy to staging') {
            when { branch 'main' }
            agent any
            steps {
                withKubeConfig([credentialsId: 'kubeconfig-staging']) {
                    sh '''
                      kubectl -n lendbridge apply -f deploy/k8s/00-namespace.yaml -f deploy/k8s/10-configmap.yaml \
                        -f deploy/k8s/30-deployment.yaml -f deploy/k8s/40-service-hpa-pdb.yaml
                      kubectl -n lendbridge set image deployment/lendbridge app="$IMAGE:$IMAGE_TAG"
                      kubectl -n lendbridge rollout status deployment/lendbridge --timeout=5m
                    '''
                }
            }
        }
        stage('Approve production') {
            when { branch 'main' }
            steps {
                timeout(time: 1, unit: 'DAYS') {
                    input message: "Promote ${IMAGE_TAG} to production?", submitter: 'release-managers'
                }
            }
        }
        stage('Deploy to production') {
            when { branch 'main' }
            agent any
            steps {
                withKubeConfig([credentialsId: 'kubeconfig-prod']) {
                    sh '''
                      kubectl -n lendbridge set image deployment/lendbridge app="$IMAGE:$IMAGE_TAG"
                      kubectl -n lendbridge rollout status deployment/lendbridge --timeout=10m \
                        || (kubectl -n lendbridge rollout undo deployment/lendbridge && exit 1)
                    '''
                }
            }
        }
    }
    post {
        failure { echo "Build failed: ${env.BUILD_URL}" }
    }
}
