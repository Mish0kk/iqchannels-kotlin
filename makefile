# iqchannels-android
.PHONY: build upload

main: build upload

build:
	./gradlew -p iqchannels-sdk build

upload:
	./gradlew -p iqchannels-sdk publishIqChannelsSDKPublicationToGitLabPackagesRepository

install:
	./gradlew install
