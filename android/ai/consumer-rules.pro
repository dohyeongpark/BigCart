# LiteRT-LM: 네이티브(.so) 코드가 이 패키지의 클래스·메서드를 이름으로 찾는다. 이름이 바뀌거나 지워지면 release 에서만 죽는다.
-keep class com.google.ai.edge.litertlm.** { *; }
