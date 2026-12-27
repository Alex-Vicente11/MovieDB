pipeline {
    agent any

    environment {
        ANDROID_HOME = '/opt/android-sdk'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        // Sin TMDB_TOKEN a proposito: ningun paso lo necesita
        stage('Prepare SDK') {
            steps {
                sh 'echo "sdk.dir=$ANDROID_HOME" > local.properties'
                sh 'chmod +x gradlew'
            }
        }

        stage('Lint') {
            steps {
                sh './gradlew lint'
            }
        }

        stage('Unit Tests') {
            steps {
                sh './gradlew testDebugUnitTest'
            }
        }

        stage('Build APK') {
            when {
                anyOf {
                    branch 'main'
                    changeRequest()
                }
            }
            steps {
                sh './gradlew assembleDebug'
            }
        }
    }

    post {
        always {
            junit allowEmptyResults: true, testResults: '**/build/test-results/**/*.xml'
        }
        success {
            echo 'Pipeline completado exitosamente!!'
        }
        failure {
            echo 'El pipeline falló, revisa el Console Output para más detalles.'
        }
    }
}