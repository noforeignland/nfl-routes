if [ $# -eq 0 ]
  then
    echo "Usage: docker-build.sh TAG"
    exit 0
fi

if [ ! -f viewer/routes/data/meta.json ] || [ ! -d viewer/routes/data/tiles ]
  then
    echo "*** NO TILES in viewer/routes/data - run NflRoutesMain first ***"
    exit 1
fi

if [ ! -f viewer/routes/config.js ]
  then
    echo "*** NO viewer/routes/config.js - it must hold the nfl-routes Mapbox token ***"
    exit 1
fi

docker build -t noforeignland/nfl-routes:latest -t noforeignland/nfl-routes:"$1" . --no-cache=true --platform=linux/amd64
