package example;

public interface LoaderInfo {
    static boolean installed(String id) {
        return LoaderInfoBinding.create().isLoaded(id);
    }

    boolean isLoaded(String id);
}
