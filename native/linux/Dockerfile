FROM alpine:3.23

RUN apk add --no-cache cmake g++ make openjdk25-jdk
ENV JAVA_HOME=/usr/lib/jvm/java-25-openjdk
WORKDIR /src
COPY build.sh /usr/local/bin/build-imgui
ENTRYPOINT ["/bin/sh", "/usr/local/bin/build-imgui"]
